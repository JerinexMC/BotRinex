package com.jerinex.pvpbot;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.MaceItem;
import net.minecraft.item.TridentItem;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;

import java.util.Random;

public class PvpBotMod implements ClientModInitializer {

    private static boolean lt4Enabled = false;
    private static String botName = "Bot";

    // Active strafe state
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
                            ctx.getSource().sendFeedback(Text.literal(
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
                            ctx.getSource().sendFeedback(Text.literal(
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
        AttackEntityCallback.EVENT.register((player, world, hand, target, hitResult) -> {
            if (!world.isClient() || !lt4Enabled) {
                return ActionResult.PASS;
            }

            // Only trigger on hits against another player
            if (!(target instanceof PlayerEntity opponent)) {
                return ActionResult.PASS;
            }

            // Don't interrupt an in-progress strafe timer
            if (ticksRemaining > 0) {
                return ActionResult.PASS;
            }

            // Weapon-only check: skip strafe if opponent is eating, gappling, potting, etc.
            if (!isHoldingWeapon(opponent)) {
                return ActionResult.PASS;
            }

            triggerRandomStrafe();
            return ActionResult.PASS;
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

    private boolean isHoldingWeapon(PlayerEntity opponent) {
        ItemStack mainHand = opponent.getMainHandStack();
        if (mainHand.isEmpty()) {
            return false;
        }
        return mainHand.isIn(ItemTags.SWORDS)
            || mainHand.isIn(ItemTags.AXES)
            || mainHand.getItem() instanceof MaceItem
            || mainHand.getItem() instanceof TridentItem;
    }

    private void triggerRandomStrafe() {
        MinecraftClient client = MinecraftClient.getInstance();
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

    private void cancelActiveStrafe(MinecraftClient client) {
        if (pendingStopCommand != null && client != null && client.player != null) {
            sendCommand(client, pendingStopCommand);
        }
        pendingStopCommand = null;
        ticksRemaining = 0;
    }

    private void sendCommand(MinecraftClient client, String commandWithoutSlash) {
        if (client.getNetworkHandler() != null) {
            client.getNetworkHandler().sendChatCommand(commandWithoutSlash);
        }
    }

    private int randomRange(int min, int max) {
        return RANDOM.nextInt((max - min) + 1) + min;
    }
}
