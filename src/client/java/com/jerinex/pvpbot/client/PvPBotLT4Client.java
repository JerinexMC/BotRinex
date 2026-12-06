package com.jerinex.pvpbot.client;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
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
    private static final Random RANDOM = new Random();

    private static final SuggestionProvider<FabricClientCommandSource> BOOL_SUGGESTIONS =
        (context, builder) -> {
            builder.suggest("true");
            builder.suggest("false");
            return builder.buildFuture();
        };

    @Override
    public void onInitializeClient() {
        registerCommands();
        registerDisconnectCleanup();
        registerHitListener();
        registerTickTimer();
    }

    private void registerDisconnectCleanup() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> cancelStrafe(client));
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(
                ClientCommandManager.literal("pvpbot")
                    .then(ClientCommandManager.literal("strafe")
                        .then(ClientCommandManager.argument("enabled", BoolArgumentType.bool())
                            .suggests(BOOL_SUGGESTIONS)
                            .executes(ctx -> {
                                strafeEnabled = BoolArgumentType.getBool(ctx, "enabled");
                                if (!strafeEnabled) {
                                    cancelStrafe(ctx.getSource().getClient());
                                }
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bPvPBot§8] §7Strafe: " + (strafeEnabled ? "§aENABLED" : "§cDISABLED")
                                ));
                                return 1;
                            })
                        )
                    )
                    .then(ClientCommandManager.literal("bot")
                        .then(ClientCommandManager.argument("name", StringArgumentType.word())
                            .executes(ctx -> {
                                botName = StringArgumentType.getString(ctx, "name");
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bPvPBot§8] §7Bot target: §f" + botName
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
            if (!level.isClientSide() || !strafeEnabled) {
                return InteractionResult.PASS;
            }

            if (ticksRemaining > 0) {
                return InteractionResult.PASS;
            }

            // Never trigger on real players (including yourself)
            if (isRealPlayer(target)) {
                return InteractionResult.PASS;
            }

            // Only trigger if the target is holding a weapon so eating/healing keeps full aggro
            if (target instanceof Player targetPlayer && !isHoldingWeapon(targetPlayer)) {
                return InteractionResult.PASS;
            }

            triggerStrafe();
            return InteractionResult.PASS;
        });
    }

    private boolean isRealPlayer(Entity entity) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.getConnection() == null) {
            return true;
        }
        var info = client.getConnection().getPlayerInfo(player.getUUID());
        // If there is no player list entry or it's a real account player, treat as real player
        return info != null && !player.getName().getString().equalsIgnoreCase(botName);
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

    private void registerTickTimer() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || ticksRemaining <= 0) {
                return;
            }

            ticksRemaining--;
            if (ticksRemaining == 0 && pendingStopCommand != null) {
                sendCommand(client, pendingStopCommand);
                pendingStopCommand = null;
            }
        });
    }

    private void triggerStrafe() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        int roll = RANDOM.nextInt(5);

        switch (roll) {
            case 0 -> {
                sendCommand(client, "herobot " + botName + " move left");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = randomRange(2, 5);
            }
            case 1 -> {
                sendCommand(client, "herobot " + botName + " move right");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = randomRange(2, 5);
            }
            case 2 -> {
                sendCommand(client, "herobot " + botName + " jump");
                pendingStopCommand = null;
                ticksRemaining = 0;
            }
            case 3 -> {
                sendCommand(client, "herobot " + botName + " move back");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = randomRange(2, 4);
            }
            case 4 -> {
                sendCommand(client, "herobot " + botName + " sneak true");
                sendCommand(client, "herobot " + botName + " jump");
                pendingStopCommand = "herobot " + botName + " sneak false";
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
