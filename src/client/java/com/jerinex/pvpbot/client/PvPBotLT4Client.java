package com.jerinex.pvpbot.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;

import java.util.Random;
import java.util.UUID;

public class PvPBotLT4Client implements ClientModInitializer {

    private static boolean strafeEnabled = false;
    private static boolean critEnabled = false;
    private static String botName = "Bot";

    private static UUID lockedOpponentUuid = null;
    private static int ticksRemaining = 0;
    private static String pendingStopCommand = null;

    private static boolean continuousJumpingForRunner = false;
    private static boolean continuousJumpingForFood = false;

    private static int lastBotSwingTick = -100;
    private static int lastCritHitTick = -100;
    private static int clientTicks = 0;
    private static final Random RANDOM = new Random();

    @Override
    public void onInitializeClient() {
        registerCommands();
        registerDisconnectCleanup();
        registerHitListener();
        registerTickLoop();
    }

    private void registerDisconnectCleanup() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> resetAllState(client));
    }

    private void resetAllState(Minecraft client) {
        cancelStrafe(client);
        stopContinuousJump(client);
        lockedOpponentUuid = null;
        clientTicks = 0;
        lastBotSwingTick = -100;
        lastCritHitTick = -100;
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(
                ClientCommandManager.literal("bot")
                    .then(ClientCommandManager.literal("strafe")
                        .then(ClientCommandManager.literal("true")
                            .executes(ctx -> {
                                strafeEnabled = true;
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §7Strafe: §aENABLED §8(Target: §f" + botName + "§8)"
                                ));
                                return 1;
                            })
                        )
                        .then(ClientCommandManager.literal("false")
                            .executes(ctx -> {
                                strafeEnabled = false;
                                cancelStrafe(ctx.getSource().getClient());
                                stopContinuousJump(ctx.getSource().getClient());
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §7Strafe: §cDISABLED"
                                ));
                                return 1;
                            })
                        )
                    )
                    .then(ClientCommandManager.literal("crit")
                        .then(ClientCommandManager.literal("true")
                            .executes(ctx -> {
                                critEnabled = true;
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §7Falling Crit Mode: §aENABLED §8(Target: §f" + botName + "§8)"
                                ));
                                return 1;
                            })
                        )
                        .then(ClientCommandManager.literal("false")
                            .executes(ctx -> {
                                critEnabled = false;
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §7Falling Crit Mode: §cDISABLED"
                                ));
                                return 1;
                            })
                        )
                    )
                    .then(ClientCommandManager.literal("name")
                        .then(ClientCommandManager.argument("botname", StringArgumentType.word())
                            .executes(ctx -> {
                                botName = StringArgumentType.getString(ctx, "botname");
                                lockedOpponentUuid = null;
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §7Bot target: §f" + botName
                                ));
                                return 1;
                            })
                        )
                    )
            );
        });
    }

    private void registerHitListener() {
        AttackEntityCallback.EVENT.register((player, level, hand, target, hitResult) -> {
            if (!level.isClientSide()) {
                return InteractionResult.PASS;
            }

            if (target instanceof Player targetPlayer && !isBotEntity(targetPlayer) && !isRealPlayer(targetPlayer)) {
                lockedOpponentUuid = targetPlayer.getUUID();
            }

            if (!strafeEnabled || ticksRemaining > 0) {
                return InteractionResult.PASS;
            }

            if (isRealPlayer(target)) {
                return InteractionResult.PASS;
            }

            if (target instanceof Player targetPlayer) {
                if (isHoldingFood(targetPlayer)) {
                    return InteractionResult.PASS;
                }
                if (!isAllowedStrafeHand(targetPlayer)) {
                    return InteractionResult.PASS;
                }
            }

            triggerStrafe();
            return InteractionResult.PASS;
        });
    }

    private void registerTickLoop() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.level == null) {
                return;
            }

            clientTicks++;

            // Handle timed strafe/sneak release
            if (ticksRemaining > 0) {
                ticksRemaining--;
                if (ticksRemaining == 0 && pendingStopCommand != null) {
                    sendCommand(client, pendingStopCommand);
                    pendingStopCommand = null;
                }
            }

            Player bot = findBotEntity(client);
            if (bot == null || !bot.isAlive() || isRealPlayer(bot)) {
                return;
            }

            // Detect when the bot swings and lands a hit on a nearby non-bot, non-real player
            Player hitOpponent = detectBotHitOpponent(client, bot);
            if (hitOpponent != null) {
                lockedOpponentUuid = hitOpponent.getUUID();
                onBotHitOpponent(client, bot, hitOpponent);
            }

            if (!strafeEnabled) {
                stopContinuousJump(client);
                return;
            }

            Player opponent = findLockedOpponent(client, bot);
            if (opponent == null || !opponent.isAlive()) {
                stopContinuousJump(client);
                return;
            }

            double distance = bot.distanceTo(opponent);
            boolean holdingFood = isHoldingFood(opponent);
            boolean opponentLookingAtBot = isLookingAt(opponent, bot);

            // 1. Opponent holding food: continuous jump until <= 4 blocks, then stop
            if (holdingFood) {
                if (continuousJumpingForRunner) {
                    continuousJumpingForRunner = false;
                    sendCommand(client, "player " + botName + " jump");
                }

                if (distance > 4.0) {
                    if (!continuousJumpingForFood) {
                        continuousJumpingForFood = true;
                        sendCommand(client, "player " + botName + " jump continuous");
                    }
                } else if (continuousJumpingForFood) {
                    continuousJumpingForFood = false;
                    sendCommand(client, "player " + botName + " stop");
                }
                return;
            } else if (continuousJumpingForFood) {
                continuousJumpingForFood = false;
                sendCommand(client, "player " + botName + " stop");
            }

            // 2. Opponent 4-10 blocks away and NOT looking at bot (running away): bunny-hop chase
            if (distance >= 4.0 && distance <= 10.0 && !opponentLookingAtBot) {
                if (!continuousJumpingForRunner) {
                    continuousJumpingForRunner = true;
                    sendCommand(client, "player " + botName + " jump continuous");
                }
            } else if (continuousJumpingForRunner) {
                continuousJumpingForRunner = false;
                sendCommand(client, "player " + botName + " jump");
            }
        });
    }

    private Player detectBotHitOpponent(Minecraft client, Player bot) {
        if (client.level == null || !bot.swinging || (clientTicks - lastBotSwingTick) <= 5) {
            return null;
        }

        for (Player candidate : client.level.getEntitiesOfClass(
            Player.class,
            bot.getBoundingBox().inflate(3.75),
            other -> other != bot && other.isAlive() && !isBotEntity(other) && other.hurtTime > 0
        )) {
            lastBotSwingTick = clientTicks;
            return candidate;
        }
        return null;
    }

    private void onBotHitOpponent(Minecraft client, Player bot, Player opponent) {
        // Falling crit behavior when /bot crit true is enabled
        boolean isFalling = !bot.onGround() && bot.getDeltaMovement().y < -0.04;
        if (critEnabled && isFalling && (clientTicks - lastCritHitTick) > 4) {
            lastCritHitTick = clientTicks;
            sendCommand(client, "player " + botName + " attack once");
        }

        if (!strafeEnabled) {
            return;
        }

        // Every time the bot hits a player holding food, jump once per hit
        if (isHoldingFood(opponent)) {
            sendCommand(client, "player " + botName + " jump once");
            return;
        }

        // Strafe only on weapon or empty hand (fist)
        if (ticksRemaining <= 0 && isAllowedStrafeHand(opponent)) {
            triggerStrafe();
        }
    }

    private Player findLockedOpponent(Minecraft client, Player bot) {
        if (client.level == null) return null;

        if (lockedOpponentUuid != null) {
            for (Player p : client.level.players()) {
                if (p.getUUID().equals(lockedOpponentUuid) && p != bot && !isBotEntity(p)) {
                    return p;
                }
            }
        }

        // Fallback to closest non-bot, non-self player if none locked yet
        Player nearest = null;
        double bestDist = Double.MAX_VALUE;
        for (Player p : client.level.players()) {
            if (p == bot || isBotEntity(p) || p.getUUID().equals(client.player.getUUID())) {
                continue;
            }
            double d = bot.distanceToSqr(p);
            if (d < bestDist) {
                bestDist = d;
                nearest = p;
            }
        }
        if (nearest != null) {
            lockedOpponentUuid = nearest.getUUID();
        }
        return nearest;
    }

    private boolean isLookingAt(Player viewer, Entity target) {
        Vec3 eyePos = viewer.getEyePosition(1.0F);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        Vec3 toTarget = targetCenter.subtract(eyePos).normalize();
        Vec3 lookVec = viewer.getLookAngle().normalize();
        // ~28 degree cone threshold
        return lookVec.dot(toTarget) > 0.88 && viewer.hasLineOfSight(target);
    }

    private boolean isHoldingFood(Player player) {
        ItemStack mainHand = player.getMainHandItem();
        return !mainHand.isEmpty() && mainHand.has(DataComponents.FOOD);
    }

    private boolean isAllowedStrafeHand(Player target) {
        ItemStack mainHand = target.getMainHandItem();
        if (mainHand.isEmpty()) {
            return true; // Fist / empty hand allowed
        }
        if (mainHand.has(DataComponents.FOOD)) {
            return false;
        }
        return mainHand.is(ItemTags.SWORDS)
            || mainHand.is(ItemTags.AXES)
            || mainHand.getItem() instanceof MaceItem
            || mainHand.getItem() instanceof TridentItem;
    }

    private Player findBotEntity(Minecraft client) {
        if (client.level == null) return null;
        for (Player p : client.level.players()) {
            if (isBotEntity(p)) {
                return p;
            }
        }
        return null;
    }

    private boolean isBotEntity(Player player) {
        return player.getName().getString().equalsIgnoreCase(botName);
    }

    private boolean isRealPlayer(Entity entity) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        if (isBotEntity(player)) {
            return false;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player != null && player.getUUID().equals(client.player.getUUID())) {
            return true;
        }
        if (client.getConnection() == null) {
            return true;
        }
        return client.getConnection().getPlayerInfo(player.getUUID()) != null;
    }

    private void triggerStrafe() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        int roll = RANDOM.nextInt(5);

        switch (roll) {
            case 0 -> {
                sendCommand(client, "player " + botName + " move left");
                pendingStopCommand = "player " + botName + " move";
                ticksRemaining = randomRange(2, 5);
            }
            case 1 -> {
                sendCommand(client, "player " + botName + " move right");
                pendingStopCommand = "player " + botName + " move";
                ticksRemaining = randomRange(2, 5);
            }
            case 2 -> {
                sendCommand(client, "player " + botName + " jump once");
                pendingStopCommand = null;
                ticksRemaining = 0;
            }
            case 3 -> {
                sendCommand(client, "player " + botName + " move backward");
                pendingStopCommand = "player " + botName + " move";
                ticksRemaining = randomRange(2, 4);
            }
            case 4 -> {
                sendCommand(client, "player " + botName + " sneak");
                sendCommand(client, "player " + botName + " jump once");
                pendingStopCommand = "player " + botName + " unsneak";
                ticksRemaining = randomRange(2, 4);
            }
        }
    }

    private void stopContinuousJump(Minecraft client) {
        if (continuousJumpingForFood) {
            continuousJumpingForFood = false;
            if (client != null && client.player != null) {
                sendCommand(client, "player " + botName + " stop");
            }
        }
        if (continuousJumpingForRunner) {
            continuousJumpingForRunner = false;
            if (client != null && client.player != null) {
                sendCommand(client, "player " + botName + " jump");
            }
        }
    }

    private void cancelStrafe(Minecraft client) {
        if (pendingStopCommand != null && client != null && client.player != null) {
            sendCommand(client, pendingStopCommand);
        }
        pendingStopCommand = null;
        ticksRemaining = 0;
    }

    private void sendCommand(Minecraft client, String commandWithoutSlash) {
        if (client.getConnection() != null) {
            client.getConnection().sendCommand(commandWithoutSlash);
        }
    }

    private int randomRange(int min, int max) {
        return RANDOM.nextInt((max - min) + 1) + min;
    }
}
