package com.jerinex.pvpbot.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;

import java.util.Random;

public class PvPBotLT4Client implements ClientModInitializer {

    private static boolean strafeEnabled = false;
    private static String botName = "Bot";

    private static int ticksRemaining = 0;
    private static String pendingStopCommand = null;
    private static int lastBotSwingTick = -100;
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
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            cancelStrafe(client);
            clientTicks = 0;
            lastBotSwingTick = -100;
        });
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
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §7Strafe: §cDISABLED"
                                ));
                                return 1;
                            })
                        )
                    )
                    .then(ClientCommandManager.literal("name")
                        .then(ClientCommandManager.argument("botname", StringArgumentType.word())
                            .executes(ctx -> {
                                botName = StringArgumentType.getString(ctx, "botname");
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
        // Triggers when you hit the bot while it holds a weapon
        AttackEntityCallback.EVENT.register((player, level, hand, target, hitResult) -> {
            if (!level.isClientSide() || !strafeEnabled || ticksRemaining > 0) {
                return InteractionResult.PASS;
            }

            if (isRealPlayer(target)) {
                return InteractionResult.PASS;
            }

            if (target instanceof Player targetPlayer && !isHoldingWeapon(targetPlayer)) {
                return InteractionResult.PASS;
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

            // Handle pending stop command timer
            if (ticksRemaining > 0) {
                ticksRemaining--;
                if (ticksRemaining == 0 && pendingStopCommand != null) {
                    sendCommand(client, pendingStopCommand);
                    pendingStopCommand = null;
                }
                return;
            }

            if (!strafeEnabled) {
                return;
            }

            // Also trigger when the bot itself lands a hit (bot swings within reach while holding a weapon)
            Player bot = findBotEntity(client);
            if (bot != null && !isRealPlayer(bot) && isHoldingWeapon(bot)) {
                if (bot.swinging && (clientTicks - lastBotSwingTick) > 6) {
                    boolean nearTarget = !client.level.getEntitiesOfClass(
                        Player.class,
                        bot.getBoundingBox().inflate(3.5),
                        other -> other != bot && other.isAlive() && other.hurtTime > 0
                    ).isEmpty();

                    if (nearTarget) {
                        lastBotSwingTick = clientTicks;
                        triggerStrafe();
                    }
                }
            }
        });
    }

    private Player findBotEntity(Minecraft client) {
        if (client.level == null) return null;
        for (Player p : client.level.players()) {
            if (p.getName().getString().equalsIgnoreCase(botName)) {
                return p;
            }
        }
        return null;
    }

    private boolean isRealPlayer(Entity entity) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player != null && player.getUUID().equals(client.player.getUUID())) {
            return true;
        }
        if (player.getName().getString().equalsIgnoreCase(botName)) {
            return false;
        }
        if (client.getConnection() == null) {
            return true;
        }
        return client.getConnection().getPlayerInfo(player.getUUID()) != null;
    }

    private boolean isHoldingWeapon(Player target) {
        ItemStack mainHand = target.getMainHandItem();
        if (mainHand.isEmpty()) {
            return false;
        }
        return mainHand.is(ItemTags.SWORDS)
            || mainHand.is(ItemTags.AXES)
            || mainHand.getItem() instanceof MaceItem
            || mainHand.getItem() instanceof TridentItem;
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
