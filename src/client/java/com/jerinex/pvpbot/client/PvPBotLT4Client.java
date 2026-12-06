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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;

import java.util.Random;

public class PvPBotLT4Client implements ClientModInitializer {

    private static boolean lt4Enabled = false;
    private static boolean debugMessages = true;
    private static String botName = "Bot";

    private static int ticksRemaining = 0;
    private static String pendingStopCommand = null;
    private static boolean announcedJoin = false;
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
        registerJoinNotice();
        registerHitListener();
        registerTickTimer();
    }

    private void registerJoinNotice() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (!announcedJoin && client.player != null) {
                announcedJoin = true;
                client.player.displayClientMessage(
                    Component.literal("§8[§bLT4§8] §7Add-on loaded. Use §f/lt4 true §7or §f/lt4 bot <name>§7."),
                    false
                );
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            announcedJoin = false;
            cancelActiveStrafe(client);
        });
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(
                ClientCommandManager.literal("lt4")
                    // /lt4 <true|false>
                    .then(ClientCommandManager.argument("enabled", BoolArgumentType.bool())
                        .suggests(BOOL_SUGGESTIONS)
                        .executes(ctx -> {
                            lt4Enabled = BoolArgumentType.getBool(ctx, "enabled");
                            if (!lt4Enabled) {
                                cancelActiveStrafe(ctx.getSource().getClient());
                            }
                            ctx.getSource().sendFeedback(Component.literal(
                                "§8[§bLT4§8] §7Mode: " + (lt4Enabled ? "§aENABLED" : "§cDISABLED")
                            ));
                            return 1;
                        })
                    )
                    // /lt4 bot <name>
                    .then(ClientCommandManager.literal("bot")
                        .then(ClientCommandManager.argument("name", StringArgumentType.word())
                            .executes(ctx -> {
                                botName = StringArgumentType.getString(ctx, "name");
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bLT4§8] §7Target bot: §f" + botName
                                ));
                                return 1;
                            })
                        )
                    )
                    // /lt4 debug <true|false>
                    .then(ClientCommandManager.literal("debug")
                        .then(ClientCommandManager.argument("enabled", BoolArgumentType.bool())
                            .suggests(BOOL_SUGGESTIONS)
                            .executes(ctx -> {
                                debugMessages = BoolArgumentType.getBool(ctx, "enabled");
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bLT4§8] §7Debug chat: " + (debugMessages ? "§aON" : "§cOFF")
                                ));
                                return 1;
                            })
                        )
                    )
                    // /lt4 status
                    .executes(ctx -> {
                        ctx.getSource().sendFeedback(Component.literal(
                            "§8[§bLT4§8] §7Mode: " + (lt4Enabled ? "§aENABLED" : "§cDISABLED")
                            + " §8| §7Bot: §f" + botName
                        ));
                        return 1;
                    })
            );
        });
    }

    private void registerHitListener() {
        AttackEntityCallback.EVENT.register((player, level, hand, target, hitResult) -> {
            if (!level.isClientSide() || !lt4Enabled) {
                return InteractionResult.PASS;
            }

            if (!(target instanceof Player opponent)) {
                return InteractionResult.PASS;
            }

            if (ticksRemaining > 0) {
                return InteractionResult.PASS;
            }

            if (!isHoldingWeapon(opponent)) {
                return InteractionResult.PASS;
            }

            triggerRandomStrafe();
            return InteractionResult.PASS;
        });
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

    private boolean isHoldingWeapon(Player opponent) {
        ItemStack mainHand = opponent.getMainHandItem();
        if (mainHand.isEmpty()) {
            return false;
        }
        return mainHand.is(ItemTags.SWORDS)
            || mainHand.is(ItemTags.AXES)
            || mainHand.getItem() instanceof MaceItem
            || mainHand.getItem() instanceof TridentItem;
    }

    private void triggerRandomStrafe() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        int choice = RANDOM.nextInt(5);

        switch (choice) {
            case 0 -> {
                int ticks = randomRange(2, 5);
                sendCommand(client, "herobot " + botName + " move left");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = ticks;
                notifyDebug(client, "Strafe LEFT (" + ticks + "t)");
            }
            case 1 -> {
                int ticks = randomRange(2, 5);
                sendCommand(client, "herobot " + botName + " move right");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = ticks;
                notifyDebug(client, "Strafe RIGHT (" + ticks + "t)");
            }
            case 2 -> {
                sendCommand(client, "herobot " + botName + " jump");
                pendingStopCommand = null;
                ticksRemaining = 0;
                notifyDebug(client, "JUMP");
            }
            case 3 -> {
                int ticks = randomRange(2, 4);
                sendCommand(client, "herobot " + botName + " move back");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = ticks;
                notifyDebug(client, "Strafe BACK (" + ticks + "t)");
            }
            case 4 -> {
                int ticks = randomRange(2, 4);
                sendCommand(client, "herobot " + botName + " sneak true");
                sendCommand(client, "herobot " + botName + " jump");
                pendingStopCommand = "herobot " + botName + " sneak false";
                ticksRemaining = ticks;
                notifyDebug(client, "SNEAK + JUMP (" + ticks + "t)");
            }
        }
    }

    private void cancelActiveStrafe(Minecraft client) {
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

    private void notifyDebug(Minecraft client, String text) {
        if (debugMessages && client.player != null) {
            client.player.displayClientMessage(
                Component.literal("§8[§bLT4§8] §7" + text),
                true
            );
        }
    }

    private int randomRange(int min, int max) {
        return RANDOM.nextInt((max - min) + 1) + min;
    }
}
