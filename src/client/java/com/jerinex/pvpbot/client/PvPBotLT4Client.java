package com.jerinex.pvpbot.client;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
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
    private static String botName = "Bot";

    private static int ticksRemaining = 0;
    private static String pendingStopCommand = null;
    private static final Random RANDOM = new Random();

    @Override
    public void onInitializeClient() {
        registerCommands();
        registerHitListener();
        registerTickTimer();
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("pvpbot")
                // /pvpbot LT4 <true|false>
                .then(ClientCommandManager.literal("LT4")
                    .then(ClientCommandManager.argument("enabled", BoolArgumentType.bool())
                        .executes(ctx -> {
                            lt4Enabled = BoolArgumentType.getBool(ctx, "enabled");
                            if (!lt4Enabled) {
                                cancelActiveStrafe(ctx.getSource().getClient());
                            }
                            ctx.getSource().sendFeedback(Component.literal(
                                "§8[§bPvPBot§8] §7LT4 Mode: " + (lt4Enabled ? "§aENABLED" : "§cDISABLED")
                            ));
                            return 1;
                        })
                    )
                )
                // /pvpbot bot <botname>
                .then(ClientCommandManager.literal("bot")
                    .then(ClientCommandManager.argument("name", StringArgumentType.word())
                        .executes(ctx -> {
                            botName = StringArgumentType.getString(ctx, "name");
                            ctx.getSource().sendFeedback(Component.literal(
                                "§8[§bPvPBot§8] §7Target HeroBot set to: §f" + botName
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
        ItemStack mainHand = opponent.getMainHandStack();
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
                // Move left for 2-5 ticks, then stop
                sendCommand(client, "herobot " + botName + " move left");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = randomRange(2, 5);
            }
            case 1 -> {
                // Move right for 2-5 ticks, then stop
                sendCommand(client, "herobot " + botName + " move right");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = randomRange(2, 5);
            }
            case 2 -> {
                // Jump once
                sendCommand(client, "herobot " + botName + " jump");
                pendingStopCommand = null;
                ticksRemaining = 0;
            }
            case 3 -> {
                // Move backward for 2-4 ticks, then stop
                sendCommand(client, "herobot " + botName + " move back");
                pendingStopCommand = "herobot " + botName + " move";
                ticksRemaining = randomRange(2, 4);
            }
            case 4 -> {
                // Sneak + jump for 2-4 ticks, then unsneak
                sendCommand(client, "herobot " + botName + " sneak true");
                sendCommand(client, "herobot " + botName + " jump");
                pendingStopCommand = "herobot " + botName + " sneak false";
                ticksRemaining = randomRange(2, 4);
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

    private int randomRange(int min, int max) {
        return RANDOM.nextInt((max - min) + 1) + min;
    }
}
