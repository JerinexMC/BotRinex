package com.jerinex.pvpbot.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public class PvPBotLT4Client implements ClientModInitializer {

    private static boolean strafeEnabled = false;
    private static boolean critEnabled = false;
    private static boolean spacingEnabled = false;
    private static boolean shieldBreakEnabled = false;
    private static boolean stunEnabled = false;
    private static boolean aggroEnabled = false;
    private static boolean cobwebEnabled = false;
    private static boolean jumpResetEnabled = false;
    private static boolean dodgeWebEnabled = false;
    private static boolean anklesEnabled = false;

    private static String botName = "Bot";
    private static UUID lockedOpponentUuid = null;

    // Strafe timer
    private static int strafeTicksRemaining = 0;
    private static String pendingStrafeStopCommand = null;

    // Continuous jump & web counter states
    private static boolean continuousJumpingForRunner = false;
    private static boolean continuousJumpingForFood = false;
    private static boolean continuousJumpingForAggro = false;
    private static boolean webJumpLeftActive = false;
    private static boolean superSpacingMode = false;
    private static boolean superSpacingBacking = false;

    // Dodgeweb state
    private static int dodgeMoveTicksRemaining = 0;
    private static boolean dodgeMovingLeft = false;
    private static boolean dodgeMovingRight = false;
    private static int dodgeFrontCooldown = 0;

    // Ankles breaker state (3-4 blocks pre-encounter, 2-5 ticks each, stops on damage)
    private static int anklesTicksRemaining = 0;
    private static int anklesCooldownTicks = 0;
    private static String anklesMoveDir = null;

    // Spacing / low-HP cobweb + gapple retreat state
    private static final int SPACING_COOLDOWN_TICKS = 400; // 20 seconds
    private static int spacingCooldownRemaining = 0;
    private static int cobwebDelayTicks = -1;
    private static boolean spacingRetreatingWithGapple = false;
    private static int gappleRetreatTicks = 0;

    // Cobweb, hitweb & stunweb state
    private static final Map<Integer, Integer> trackedCobwebSlots = new HashMap<>();
    private static int fallbackCobwebCount = 64;
    private static int estimatedOpponentCobwebs = 64;
    private static int cobwebCooldownTicks = 0;
    private static int botHitCounter = 0;
    private static int nextHitwebThreshold = 6; // rolls 4..9
    private static int pendingHitwebTicks = -1;
    private static boolean pendingHitwebBehindDown = false;
    private static boolean pendingStunWeb = false;
    private static boolean prevOpponentOnGround = true;

    // Shieldbreak, stun & bot shielding state
    private static boolean wasBotShielding = false;
    private static boolean botForcedShieldActive = false;
    private static int botShieldHoldTicks = 0;
    private static int lastShieldBreakTick = -100;
    private static int stunFollowUpTicks = -1;
    private static int lastShieldFlashTick = -100;
    private static int lastShieldJumpTick = -100;

    // Jumpreset state (1-3 ticks after getting hit, 60% chance)
    private static int pendingJumpResetTicks = -1;

    // Food buff trigger tracking
    private static boolean wasHoldingGapples = false;
    private static boolean wasHoldingOtherFood = false;
    private static int foodBuffCooldownTicks = 0;

    // Swing & crit tracking
    private static int lastBotSwingTick = -100;
    private static int lastCritHitTick = -100;
    private static float prevBotHealth = -1.0F;
    private static int clientTicks = 0;
    private static final Random RANDOM = new Random();

    private enum CobwebType {
        PREDICT_JUMP,
        HITWEB,
        STUNWEB,
        SPACING_LOW_HP
    }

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
        clearWebCombatStates(client);
        stopBotForcedShield(client);
        stopAnklesBreaker(client);
        dodgeMoveTicksRemaining = 0;
        dodgeMovingLeft = false;
        dodgeMovingRight = false;
        dodgeFrontCooldown = 0;
        if (wasBotShielding && client != null && client.player != null) {
            sendCommand(client, "effect clear " + botName + " minecraft:slowness");
        }
        if (spacingRetreatingWithGapple && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " use");
            sendCommand(client, "player " + botName + " move");
        }
        wasBotShielding = false;
        spacingRetreatingWithGapple = false;
        gappleRetreatTicks = 0;
        cobwebDelayTicks = -1;
        stunFollowUpTicks = -1;
        pendingJumpResetTicks = -1;
        pendingHitwebTicks = -1;
        pendingStunWeb = false;
        wasHoldingGapples = false;
        wasHoldingOtherFood = false;
        foodBuffCooldownTicks = 0;
        spacingCooldownRemaining = 0;
        cobwebCooldownTicks = 0;
        lockedOpponentUuid = null;
        trackedCobwebSlots.clear();
        fallbackCobwebCount = 64;
        estimatedOpponentCobwebs = 64;
        botHitCounter = 0;
        nextHitwebThreshold = randomRange(4, 9);
        prevOpponentOnGround = true;
        prevBotHealth = -1.0F;
        clientTicks = 0;
        lastBotSwingTick = -100;
        lastCritHitTick = -100;
        lastShieldBreakTick = -100;
        lastShieldFlashTick = -100;
        lastShieldJumpTick = -100;
    }

    private static Map<String, Boolean> getSettingsSnapshot() {
        Map<String, Boolean> map = new LinkedHashMap<>();
        map.put("strafe", strafeEnabled);
        map.put("crit", critEnabled);
        map.put("spacing", spacingEnabled);
        map.put("shieldbreak", shieldBreakEnabled);
        map.put("stun", stunEnabled);
        map.put("aggro", aggroEnabled);
        map.put("cobweb", cobwebEnabled);
        map.put("jumpreset", jumpResetEnabled);
        map.put("dodgeweb", dodgeWebEnabled);
        map.put("ankles", anklesEnabled);
        return map;
    }

    private static void setSettingByName(String key, boolean val, Minecraft client) {
        switch (key) {
            case "strafe" -> {
                strafeEnabled = val;
                if (!val) {
                    cancelStrafe(client);
                    stopContinuousJump(client);
                }
            }
            case "crit" -> critEnabled = val;
            case "spacing" -> {
                spacingEnabled = val;
                if (!val && spacingRetreatingWithGapple) {
                    spacingRetreatingWithGapple = false;
                    sendCommand(client, "player " + botName + " use");
                    sendCommand(client, "player " + botName + " move");
                }
            }
            case "shieldbreak" -> {
                shieldBreakEnabled = val;
                if (!val && wasBotShielding) {
                    wasBotShielding = false;
                    sendCommand(client, "effect clear " + botName + " minecraft:slowness");
                }
            }
            case "stun" -> stunEnabled = val;
            case "aggro" -> {
                aggroEnabled = val;
                if (!val && continuousJumpingForAggro) {
                    continuousJumpingForAggro = false;
                    sendCommand(client, "player " + botName + " jump");
                }
            }
            case "cobweb" -> {
                cobwebEnabled = val;
                if (!val) {
                    clearWebCombatStates(client);
                }
            }
            case "jumpreset" -> {
                jumpResetEnabled = val;
                if (!val) {
                    pendingJumpResetTicks = -1;
                }
            }
            case "dodgeweb" -> {
                dodgeWebEnabled = val;
                if (!val && (dodgeMovingLeft || dodgeMovingRight)) {
                    dodgeMovingLeft = false;
                    dodgeMovingRight = false;
                    dodgeMoveTicksRemaining = 0;
                    sendCommand(client, "player " + botName + " move");
                }
            }
            case "ankles" -> {
                anklesEnabled = val;
                if (!val) {
                    stopAnklesBreaker(client);
                }
            }
            default -> {
            }
        }
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(
                ClientCommandManager.literal("bot")
                    .then(ClientCommandManager.literal("enable")
                        .then(ClientCommandManager.literal("all")
                            .executes(ctx -> {
                                Minecraft mc = Minecraft.getInstance();
                                for (String key : getSettingsSnapshot().keySet()) {
                                    setSettingByName(key, true, mc);
                                }
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §aAll settings ENABLED §8(Target: §f" + botName + "§8)"
                                ));
                                return 1;
                            })
                        )
                    )
                    .then(ClientCommandManager.literal("list")
                        .executes(ctx -> {
                            ctx.getSource().sendFeedback(Component.literal(
                                "§8[§bBot§8] §7Settings for §f" + botName + "§7:"
                            ));
                            for (Map.Entry<String, Boolean> entry : getSettingsSnapshot().entrySet()) {
                                String status = entry.getValue() ? "§atrue" : "§cfalse";
                                ctx.getSource().sendFeedback(Component.literal(
                                    "  §7- §f" + entry.getKey() + "§7: " + status
                                ));
                            }
                            return 1;
                        })
                        .then(ClientCommandManager.literal("gui")
                            .executes(ctx -> {
                                Minecraft mc = Minecraft.getInstance();
                                mc.execute(() -> mc.setScreen(new BotSettingsScreen()));
                                return 1;
                            })
                        )
                    )
                    .then(toggleBranch("strafe", val -> setSettingByName("strafe", val, Minecraft.getInstance())))
                    .then(toggleBranch("crit", val -> setSettingByName("crit", val, Minecraft.getInstance())))
                    .then(toggleBranch("spacing", val -> setSettingByName("spacing", val, Minecraft.getInstance())))
                    .then(toggleBranch("shieldbreak", val -> setSettingByName("shieldbreak", val, Minecraft.getInstance())))
                    .then(toggleBranch("stun", val -> setSettingByName("stun", val, Minecraft.getInstance())))
                    .then(toggleBranch("aggro", val -> setSettingByName("aggro", val, Minecraft.getInstance())))
                    .then(toggleBranch("cobweb", val -> setSettingByName("cobweb", val, Minecraft.getInstance())))
                    .then(toggleBranch("jumpreset", val -> setSettingByName("jumpreset", val, Minecraft.getInstance())))
                    .then(toggleBranch("dodgeweb", val -> setSettingByName("dodgeweb", val, Minecraft.getInstance())))
                    .then(toggleBranch("ankles", val -> setSettingByName("ankles", val, Minecraft.getInstance())))
                    .then(ClientCommandManager.literal("name")
                        .then(ClientCommandManager.argument("botname", StringArgumentType.word())
                            .executes(ctx -> {
                                botName = StringArgumentType.getString(ctx, "botname");
                                lockedOpponentUuid = null;
                                trackedCobwebSlots.clear();
                                fallbackCobwebCount = 64;
                                estimatedOpponentCobwebs = 64;
                                botHitCounter = 0;
                                prevBotHealth = -1.0F;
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

    private com.mojang.brigadier.builder.LiteralArgumentBuilder<net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> toggleBranch(
        String label,
        java.util.function.Consumer<Boolean> setter
    ) {
        return ClientCommandManager.literal(label)
            .then(ClientCommandManager.literal("true")
                .executes(ctx -> {
                    setter.accept(true);
                    ctx.getSource().sendFeedback(Component.literal(
                        "§8[§bBot§8] §7" + label + ": §aENABLED §8(Target: §f" + botName + "§8)"
                    ));
                    return 1;
                })
            )
            .then(ClientCommandManager.literal("false")
                .executes(ctx -> {
                    setter.accept(false);
                    ctx.getSource().sendFeedback(Component.literal(
                        "§8[§bBot§8] §7" + label + ": §cDISABLED"
                    ));
                    return 1;
                })
            );
    }

    private void registerHitListener() {
        AttackEntityCallback.EVENT.register((player, level, hand, target, hitResult) -> {
            if (!level.isClientSide()) {
                return InteractionResult.PASS;
            }

            if (target instanceof Player targetPlayer && !isBotEntity(targetPlayer) && !isRealPlayer(targetPlayer)) {
                lockedOpponentUuid = targetPlayer.getUUID();
            }

            if (!strafeEnabled || strafeTicksRemaining > 0) {
                return InteractionResult.PASS;
            }

            if (isRealPlayer(target)) {
                return InteractionResult.PASS;
            }

            if (target instanceof Player targetPlayer) {
                if (isHoldingFood(targetPlayer) || !isAllowedStrafeHand(targetPlayer)) {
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

            if (spacingCooldownRemaining > 0) {
                spacingCooldownRemaining--;
            }
            if (cobwebCooldownTicks > 0) {
                cobwebCooldownTicks--;
            }
            if (foodBuffCooldownTicks > 0) {
                foodBuffCooldownTicks--;
            }
            if (dodgeFrontCooldown > 0) {
                dodgeFrontCooldown--;
            }
            if (anklesCooldownTicks > 0) {
                anklesCooldownTicks--;
            }

            if (strafeTicksRemaining > 0) {
                strafeTicksRemaining--;
                if (strafeTicksRemaining == 0 && pendingStrafeStopCommand != null) {
                    sendCommand(client, pendingStrafeStopCommand);
                    pendingStrafeStopCommand = null;
                }
            }

            Player bot = findBotEntity(client);
            if (bot == null || !bot.isAlive() || isRealPlayer(bot)) {
                return;
            }

            handleAutomaticFoodBuffs(client, bot);
            scanBotHotbarCobwebs(bot);
            Player opponent = findLockedOpponent(client, bot);
            if (opponent != null && opponent.getMainHandItem().is(Items.COBWEB)) {
                estimatedOpponentCobwebs = Math.max(opponent.getMainHandItem().getCount(), estimatedOpponentCobwebs);
            }

            boolean botTookDamage = bot.hurtTime > 0 || (prevBotHealth >= 0 && bot.getHealth() < prevBotHealth - 0.01F);
            prevBotHealth = bot.getHealth();
            boolean isBotFalling = !bot.onGround() && bot.getDeltaMovement().y < -0.04;

            if (botTookDamage && anklesTicksRemaining > 0) {
                stopAnklesBreaker(client);
            }

            // Aggro setting: purely continuous jumping
            if (aggroEnabled) {
                if (!continuousJumpingForAggro) {
                    continuousJumpingForAggro = true;
                    sendCommand(client, "player " + botName + " jump continuous");
                }
            } else if (continuousJumpingForAggro) {
                continuousJumpingForAggro = false;
                sendCommand(client, "player " + botName + " jump");
            }

            // Dodgeweb setting
            if (dodgeWebEnabled) {
                handleDodgeWeb(client, bot, botTookDamage);
            }

            // Ankles setting (pre-encounter 3-4 blocks away, 2-5 ticks each)
            if (anklesEnabled) {
                handleAnklesBreaker(client, bot, opponent, botTookDamage);
            }

            // Jumpreset: 1-3 ticks after getting hit, 60% chance
            if (jumpResetEnabled) {
                if (botTookDamage && pendingJumpResetTicks < 0 && RANDOM.nextFloat() < 0.60F) {
                    pendingJumpResetTicks = randomRange(1, 3);
                }
                if (pendingJumpResetTicks > 0) {
                    pendingJumpResetTicks--;
                    if (pendingJumpResetTicks == 0) {
                        sendCommand(client, "player " + botName + " jump once");
                    }
                }
            } else {
                pendingJumpResetTicks = -1;
            }

            // Stun follow-up attack (1-3 ticks after breaking shield with axe) + stunweb
            if (stunFollowUpTicks > 0) {
                stunFollowUpTicks--;
                if (stunFollowUpTicks == 0) {
                    if (stunEnabled) {
                        sendCommand(client, "player " + botName + " attack once");
                    }
                    if (pendingStunWeb && cobwebEnabled && opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 4.0) {
                        pendingStunWeb = false;
                        BlockPos behindSpot = getBehindOpponentPos(opponent, false);
                        executeCob(client, bot, behindSpot, CobwebType.STUNWEB);
                    }
                }
            }

            // Delayed hitweb (3-6 ticks after hit)
            if (pendingHitwebTicks > 0) {
                pendingHitwebTicks--;
                if (pendingHitwebTicks == 0) {
                    if (cobwebEnabled && opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 4.0) {
                        BlockPos targetPos = getBehindOpponentPos(opponent, pendingHitwebBehindDown);
                        executeCob(client, bot, targetPos, CobwebType.HITWEB);
                    }
                }
            }

            // Spacing cobweb delay: 3 ticks after bot gets hit under heavy low-HP trade
            if (cobwebDelayTicks > 0) {
                cobwebDelayTicks--;
                if (cobwebDelayTicks == 0) {
                    executeCobwebAndGappleRetreat(client, bot, opponent);
                }
            }

            // Gapple retreat timer
            if (spacingRetreatingWithGapple) {
                gappleRetreatTicks--;
                boolean stillHoldingGapple = isHoldingGoldenApple(bot);
                if (!stillHoldingGapple || gappleRetreatTicks <= 0 || bot.getHealth() >= bot.getMaxHealth() - 0.5F) {
                    spacingRetreatingWithGapple = false;
                    gappleRetreatTicks = 0;
                    sendCommand(client, "player " + botName + " use");
                    sendCommand(client, "player " + botName + " move");
                }
            }

            // Shieldbreak & bot shielding logic
            if (shieldBreakEnabled) {
                handleShieldBreakLogic(client, bot, opponent);
            } else if (wasBotShielding) {
                wasBotShielding = false;
                sendCommand(client, "effect clear " + botName + " minecraft:slowness");
            }

            handleBotShieldingLogic(client, bot, opponent, botTookDamage);

            // Automatic anti-shield when opponent holds food or runs away (not looking at bot)
            if (opponent != null && opponent.isAlive()) {
                boolean oppHoldingFood = isHoldingFood(opponent);
                boolean oppRunningAway = !isLookingAt(opponent, bot)
                    && opponent.getDeltaMovement().horizontalDistanceSqr() > 0.008;

                if (oppHoldingFood || oppRunningAway) {
                    sendCommand(client, "player " + botName + " use");
                }
            }

            // Detect opponent jumping toward bot for predicted jump cobweb (<= 4 blocks)
            if (cobwebEnabled && opponent != null && opponent.isAlive()) {
                boolean justJumped = prevOpponentOnGround && !opponent.onGround() && opponent.getDeltaMovement().y > 0.05;
                prevOpponentOnGround = opponent.onGround();

                if (justJumped && cobwebCooldownTicks <= 0 && bot.distanceTo(opponent) <= 4.0) {
                    Vec3 toBot = bot.position().subtract(opponent.position());
                    Vec3 flatDir = new Vec3(toBot.x, 0, toBot.z).normalize();
                    Vec3 velFlat = new Vec3(opponent.getDeltaMovement().x, 0, opponent.getDeltaMovement().z);
                    boolean jumpingTowardBot = (velFlat.lengthSqr() > 0.002 && velFlat.normalize().dot(flatDir) > 0.45)
                        || flatDir.lengthSqr() > 0.01;

                    if (jumpingTowardBot) {
                        BlockPos behindPos = getBehindOpponentPos(opponent, RANDOM.nextBoolean());
                        executeCob(client, bot, behindPos, CobwebType.PREDICT_JUMP);
                    }
                }

                // Opponent-on-cobweb counter: jump continuous + move left OR super spacing mode
                handleOpponentOnCobweb(client, bot, opponent);
            }

            // Falling crit mode: every hit while falling is a critical hit
            if (critEnabled && isBotFalling) {
                sendCommand(client, "player " + botName + " unsprint");
                if (opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 3.7 && (clientTicks - lastCritHitTick) >= 5) {
                    lastCritHitTick = clientTicks;
                    sendCommand(client, "player " + botName + " attack once");
                }
            }

            // Detect bot landing a hit on locked opponent
            Player hitOpponent = detectBotHitOpponent(client, bot, opponent);
            if (hitOpponent != null) {
                lockedOpponentUuid = hitOpponent.getUUID();
                opponent = hitOpponent;
                onBotHitOpponent(client, bot, hitOpponent, isBotFalling);
            }

            // Spacing trigger on low-HP hit (<= 4 hearts, opponent has more HP, <= 4 blocks)
            if (spacingEnabled && botTookDamage && cobwebDelayTicks < 0 && !spacingRetreatingWithGapple && spacingCooldownRemaining <= 0) {
                if (opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 4.0 && bot.getHealth() <= 8.0F && opponent.getHealth() > bot.getHealth()) {
                    if (getEffectiveCobwebCount() > 0 && canUseCobwebByConservation(CobwebType.SPACING_LOW_HP)) {
                        cobwebDelayTicks = 3;
                        spacingCooldownRemaining = SPACING_COOLDOWN_TICKS;
                    }
                }
            }

            // Strafe / food chase / runner bunny-hop logic
            if (!strafeEnabled) {
                stopContinuousJump(client);
                return;
            }

            if (opponent == null || !opponent.isAlive()) {
                stopContinuousJump(client);
                return;
            }

            if (spacingRetreatingWithGapple || webJumpLeftActive || superSpacingMode || dodgeMovingLeft || dodgeMovingRight || anklesTicksRemaining > 0) {
                return;
            }

            double distance = bot.distanceTo(opponent);
            boolean holdingFood = isHoldingFood(opponent);
            boolean opponentLookingAtBot = isLookingAt(opponent, bot);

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

    private void handleDodgeWeb(Minecraft client, Player bot, boolean botTookDamage) {
        Level level = client.level;
        if (level == null) return;

        Vec3 look = bot.getLookAngle().normalize();
        Vec3 flatLook = new Vec3(look.x, 0, look.z);
        if (flatLook.lengthSqr() < 0.001) {
            flatLook = new Vec3(0, 0, 1);
        } else {
            flatLook = flatLook.normalize();
        }
        Vec3 flatRight = new Vec3(-flatLook.z, 0, flatLook.x);

        BlockPos base = bot.blockPosition();
        BlockPos leftPos = BlockPos.containing(bot.getX() - flatRight.x * 1.0, bot.getY(), bot.getZ() - flatRight.z * 1.0);
        BlockPos rightPos = BlockPos.containing(bot.getX() + flatRight.x * 1.0, bot.getY(), bot.getZ() + flatRight.z * 1.0);
        BlockPos frontPos = BlockPos.containing(bot.getX() + flatLook.x * 1.0, bot.getY(), bot.getZ() + flatLook.z * 1.0);
        BlockPos backPos = BlockPos.containing(bot.getX() - flatLook.x * 1.0, bot.getY(), bot.getZ() - flatLook.z * 1.0);

        boolean webLeft = isCobwebAt(level, leftPos) || isCobwebAt(level, leftPos.above());
        boolean webRight = isCobwebAt(level, rightPos) || isCobwebAt(level, rightPos.above());
        boolean webFront = isCobwebAt(level, frontPos) || isCobwebAt(level, frontPos.above());
        boolean webBehind = isCobwebAt(level, backPos) || isCobwebAt(level, backPos.above()) || isCobwebAt(level, base.below());

        if (dodgeMoveTicksRemaining > 0) {
            dodgeMoveTicksRemaining--;
            boolean stillWebbedOnSide = (dodgeMovingLeft && webRight) || (dodgeMovingRight && webLeft);
            if (!stillWebbedOnSide && dodgeMoveTicksRemaining == 0) {
                dodgeMovingLeft = false;
                dodgeMovingRight = false;
                sendCommand(client, "player " + botName + " move");
            } else if (!stillWebbedOnSide && !webLeft && !webRight) {
                dodgeMoveTicksRemaining = 0;
                dodgeMovingLeft = false;
                dodgeMovingRight = false;
                sendCommand(client, "player " + botName + " move");
            }
        }

        // Cobweb 1 block on left -> move right for 2-5 ticks or until not touching cobweb
        if (webLeft && !dodgeMovingRight) {
            dodgeMovingRight = true;
            dodgeMovingLeft = false;
            dodgeMoveTicksRemaining = randomRange(2, 5);
            sendCommand(client, "player " + botName + " move right");
        }

        // Cobweb 1 block on right -> move left for 2-5 ticks or until not touching cobweb
        if (webRight && !dodgeMovingLeft) {
            dodgeMovingLeft = true;
            dodgeMovingRight = false;
            dodgeMoveTicksRemaining = randomRange(2, 5);
            sendCommand(client, "player " + botName + " move left");
        }

        // Cobweb in front -> jump once
        if (webFront && dodgeFrontCooldown <= 0) {
            dodgeFrontCooldown = 8;
            sendCommand(client, "player " + botName + " jump once");
        }

        // Cobweb behind -> jump once (jump reset) whenever bot gets hit
        if (webBehind && botTookDamage) {
            sendCommand(client, "player " + botName + " jump once");
        }
    }

    private void handleAnklesBreaker(Minecraft client, Player bot, Player opponent, boolean botTookDamage) {
        if (botTookDamage) {
            stopAnklesBreaker(client);
            return;
        }

        if (anklesTicksRemaining > 0) {
            anklesTicksRemaining--;
            if (anklesTicksRemaining == 0) {
                anklesMoveDir = null;
                sendCommand(client, "player " + botName + " move");
            }
            return;
        }

        if (anklesCooldownTicks > 0 || opponent == null || !opponent.isAlive()) {
            return;
        }

        double dist = bot.distanceTo(opponent);
        if (dist >= 3.0 && dist <= 4.0 && RANDOM.nextInt(5) == 0) {
            String[] dirs = {"move left", "move right", "move forward", "move backward"};
            anklesMoveDir = dirs[RANDOM.nextInt(dirs.length)];
            anklesTicksRemaining = randomRange(2, 5);
            anklesCooldownTicks = randomRange(10, 18);
            sendCommand(client, "player " + botName + " " + anklesMoveDir);
        }
    }

    private void handleBotShieldingLogic(Minecraft client, Player bot, Player opponent, boolean botTookDamage) {
        boolean hasOffhandShield = bot.getOffhandItem().is(Items.SHIELD) || bot.getOffhandItem().getItem() instanceof ShieldItem;
        if (!hasOffhandShield) {
            if (botForcedShieldActive) {
                stopBotForcedShield(client);
            }
            return;
        }

        boolean oppHoldingWeapon = opponent != null && opponent.isAlive() && isWeaponItem(opponent.getMainHandItem());
        boolean oppLookingAtBot = opponent != null && isLookingAt(opponent, bot);
        boolean oppRunningOutOfVision = opponent != null && !oppLookingAtBot && opponent.getDeltaMovement().horizontalDistanceSqr() > 0.008;

        if (!oppHoldingWeapon || oppRunningOutOfVision) {
            if (botForcedShieldActive) {
                stopBotForcedShield(client);
            }
            return;
        }

        if (botForcedShieldActive) {
            botShieldHoldTicks--;

            // If hit while shielding, use once to counter-attack and immediately continue shielding
            if (botTookDamage) {
                sendCommand(client, "player " + botName + " use once");
                sendCommand(client, "player " + botName + " use continuous");
            }

            // 40% chance to jump once while shielding, adapting to stop jumping if webbed while shielding
            boolean botWebbed = isBotWebbed(client, bot);
            if (!botWebbed && (clientTicks - lastShieldJumpTick) >= 10 && RANDOM.nextFloat() < 0.40F) {
                lastShieldJumpTick = clientTicks;
                sendCommand(client, "player " + botName + " jump once");
            }

            if (botShieldHoldTicks <= 0) {
                stopBotForcedShield(client);
            }
            return;
        }

        // 2.8 - 3.4 blocks away: 30% chance to hold shield for 3.5s (70 ticks)
        double dist = bot.distanceTo(opponent);
        if (dist >= 2.8 && dist <= 3.4 && RANDOM.nextFloat() < 0.30F) {
            startBotForcedShield(client, bot, 70);
        }
    }

    private void startBotForcedShield(Minecraft client, Player bot, int holdTicks) {
        equipPreferredShieldWeapon(client, bot);
        botForcedShieldActive = true;
        botShieldHoldTicks = Math.max(botShieldHoldTicks, holdTicks);
        sendCommand(client, "player " + botName + " use continuous");
    }

    private void stopBotForcedShield(Minecraft client) {
        if (botForcedShieldActive) {
            botForcedShieldActive = false;
            botShieldHoldTicks = 0;
            sendCommand(client, "player " + botName + " stop");
        }
    }

    private void equipPreferredShieldWeapon(Minecraft client, Player bot) {
        // Prefer sword first, then axe; if neither in hotbar, leave/fist
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(ItemTags.SWORDS)) {
                sendCommand(client, "player " + botName + " hotbar " + (i + 1));
                return;
            }
        }
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && (stack.getItem() instanceof AxeItem || stack.is(ItemTags.AXES))) {
                sendCommand(client, "player " + botName + " hotbar " + (i + 1));
                return;
            }
        }
    }

    private boolean isWeaponItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return stack.is(ItemTags.SWORDS)
            || stack.is(ItemTags.AXES)
            || stack.getItem() instanceof MaceItem
            || stack.getItem() instanceof TridentItem;
    }

    private boolean isCobwebAt(Level level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.COBWEB);
    }

    private boolean isBotWebbed(Minecraft client, Player bot) {
        Level level = client.level;
        if (level == null) return false;
        BlockPos pos = bot.blockPosition();
        return isCobwebAt(level, pos) || isCobwebAt(level, pos.above()) || isCobwebAt(level, pos.below());
    }

    private void handleAutomaticFoodBuffs(Minecraft client, Player bot) {
        boolean holdingGapple = isHoldingGoldenApple(bot);
        boolean holdingOtherFood = !holdingGapple && isHoldingFood(bot);

        if (holdingGapple) {
            if (!wasHoldingGapples && foodBuffCooldownTicks <= 0) {
                wasHoldingGapples = true;
                wasHoldingOtherFood = false;
                foodBuffCooldownTicks = 20;
                sendCommand(client, "effect give " + botName + " minecraft:resistance 1 1 true");
                sendCommand(client, "effect give " + botName + " minecraft:regeneration 2 1 true");
                sendCommand(client, "effect give " + botName + " minecraft:saturation 1 254 true");
            }
        } else {
            wasHoldingGapples = false;
        }

        if (holdingOtherFood) {
            if (!wasHoldingOtherFood && foodBuffCooldownTicks <= 0) {
                wasHoldingOtherFood = true;
                foodBuffCooldownTicks = 20;
                sendCommand(client, "effect give " + botName + " minecraft:saturation 1 254 true");
                sendCommand(client, "effect give " + botName + " minecraft:regeneration 3 1 true");
                sendCommand(client, "effect give " + botName + " minecraft:resistance 1 0 true");
            }
        } else {
            wasHoldingOtherFood = false;
        }
    }

    private void handleOpponentOnCobweb(Minecraft client, Player bot, Player opponent) {
        Level level = client.level;
        if (level == null) return;

        BlockPos oppPos = opponent.blockPosition();
        boolean oppOnCobweb = level.getBlockState(oppPos).is(Blocks.COBWEB)
            || level.getBlockState(oppPos.above()).is(Blocks.COBWEB)
            || level.getBlockState(oppPos.below()).is(Blocks.COBWEB);

        if (!oppOnCobweb) {
            if (webJumpLeftActive) {
                webJumpLeftActive = false;
                sendCommand(client, "player " + botName + " jump");
                sendCommand(client, "player " + botName + " move");
            }
            if (superSpacingMode) {
                superSpacingMode = false;
                superSpacingBacking = false;
                sendCommand(client, "player " + botName + " move");
            }
            return;
        }

        if (!webJumpLeftActive && !superSpacingMode) {
            if (RANDOM.nextBoolean()) {
                webJumpLeftActive = true;
                sendCommand(client, "player " + botName + " jump continuous");
                sendCommand(client, "player " + botName + " move left");
            } else {
                superSpacingMode = true;
                superSpacingBacking = false;
            }
        }

        if (webJumpLeftActive) {
            sendCommand(client, "player " + botName + " jump continuous");
            sendCommand(client, "player " + botName + " move left");
        } else if (superSpacingMode) {
            double dist = bot.distanceTo(opponent);
            if (dist <= 2.85) {
                if (!superSpacingBacking) {
                    superSpacingBacking = true;
                    sendCommand(client, "player " + botName + " move backward");
                }
            } else if (dist >= 3.0 && dist <= 4.0) {
                if (superSpacingBacking) {
                    superSpacingBacking = false;
                    sendCommand(client, "player " + botName + " move");
                }
            }
        }
    }

    private BlockPos getBehindOpponentPos(Player opponent, boolean behindDown) {
        Vec3 look = opponent.getLookAngle().normalize();
        Vec3 back = new Vec3(-look.x, 0, -look.z);
        if (back.lengthSqr() < 0.001) {
            back = new Vec3(0, 0, -1);
        } else {
            back = back.normalize();
        }
        int yOffset = behindDown ? -1 : 0;
        return BlockPos.containing(
            opponent.getX() + back.x * 1.0,
            opponent.getY() + yOffset,
            opponent.getZ() + back.z * 1.0
        );
    }

    private boolean canUseCobwebByConservation(CobwebType type) {
        int botWebs = getEffectiveCobwebCount();
        if (botWebs <= 0) {
            return false;
        }

        if (botWebs <= 15) {
            return type == CobwebType.STUNWEB || type == CobwebType.HITWEB;
        }

        if (botWebs <= 30) {
            return estimatedOpponentCobwebs <= botWebs + 4;
        }

        return true;
    }

    private void executeCob(Minecraft client, Player bot, BlockPos targetPos, CobwebType type) {
        if (!cobwebEnabled || cobwebCooldownTicks > 0) {
            return;
        }
        if (client.level == null || bot.distanceToSqr(Vec3.atCenterOf(targetPos)) > 16.0) {
            return;
        }
        if (!canUseCobwebByConservation(type)) {
            return;
        }

        if (!client.level.getBlockState(targetPos).isAir() || client.level.getBlockState(targetPos.below()).isAir()) {
            return;
        }

        int webSlot = consumeOneCobweb(bot);
        if (webSlot == -1) {
            return;
        }

        cobwebCooldownTicks = randomRange(40, 100);

        sendCommand(client, "player " + botName + " look down");
        sendCommand(client, "player " + botName + " hotbar " + webSlot);
        sendCommand(client, "player " + botName + " attack once");
        sendCommand(client, "setblock " + targetPos.getX() + " " + targetPos.getY() + " " + targetPos.getZ() + " minecraft:cobweb replace");
        sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + targetPos.getX() + " " + targetPos.getY() + " " + targetPos.getZ() + " 1.0 1.0");
    }

    private void handleShieldBreakLogic(Minecraft client, Player bot, Player opponent) {
        boolean isShielding = isShielding(bot);
        if (isShielding && !wasBotShielding) {
            wasBotShielding = true;
            sendCommand(client, "effect give " + botName + " minecraft:slowness infinite 3 true");
        } else if (!isShielding && wasBotShielding) {
            wasBotShielding = false;
            sendCommand(client, "effect clear " + botName + " minecraft:slowness");
        }

        if (isShielding && opponent != null && opponent.isAlive() && (clientTicks - lastShieldFlashTick) > 6) {
            if (opponent.swinging && bot.distanceTo(opponent) <= 3.6) {
                lastShieldFlashTick = clientTicks;
                sendCommand(client, "player " + botName + " use once");
            }
        }

        // Shieldbreak ONLY 3.1 blocks or nearer
        boolean opponentShieldingClose = (opponent != null && opponent.isAlive() && opponent.isBlocking() && bot.distanceTo(opponent) <= 3.1);
        if (!opponentShieldingClose && client.level != null) {
            for (Player other : client.level.getEntitiesOfClass(
                Player.class,
                bot.getBoundingBox().inflate(3.1),
                p -> p != bot && !isBotEntity(p) && p.isBlocking() && bot.distanceTo(p) <= 3.1
            )) {
                opponentShieldingClose = true;
                break;
            }
        }

        if (opponentShieldingClose && (clientTicks - lastShieldBreakTick) >= 2) {
            lastShieldBreakTick = clientTicks;
            sendCommand(client, "player " + botName + " hotbar 3");
            sendCommand(client, "player " + botName + " attack once");
            if (stunEnabled) {
                stunFollowUpTicks = randomRange(1, 3);
                if (cobwebEnabled) {
                    pendingStunWeb = true;
                }
            }
        }
    }

    private void executeCobwebAndGappleRetreat(Minecraft client, Player bot, Player opponent) {
        if (opponent == null || !opponent.isAlive() || bot.distanceTo(opponent) > 4.0) {
            return;
        }

        int webSlot = consumeOneCobweb(bot);
        if (webSlot == -1) {
            return;
        }

        cobwebCooldownTicks = randomRange(40, 100);
        sendCommand(client, "player " + botName + " look down");
        sendCommand(client, "player " + botName + " hotbar " + webSlot);
        sendCommand(client, "player " + botName + " attack once");

        if (!isBotEntity(opponent) && !isRealPlayer(opponent)) {
            BlockPos webPos = getBehindOpponentPos(opponent, RANDOM.nextBoolean());
            if (client.level != null && client.level.getBlockState(webPos).isAir() && !client.level.getBlockState(webPos.below()).isAir()) {
                sendCommand(client, "setblock " + webPos.getX() + " " + webPos.getY() + " " + webPos.getZ() + " minecraft:cobweb replace");
                sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + webPos.getX() + " " + webPos.getY() + " " + webPos.getZ() + " 1.0 1.0");
            }
        }

        int gappleSlot = findHotbarSlot(bot, this::isGoldenApple);
        if (gappleSlot != -1) {
            sendCommand(client, "player " + botName + " hotbar " + gappleSlot);
            sendCommand(client, "player " + botName + " use continuous");
            sendCommand(client, "player " + botName + " move backward");
            spacingRetreatingWithGapple = true;
            gappleRetreatTicks = 36;
        }
    }

    private Player detectBotHitOpponent(Minecraft client, Player bot, Player lockedOpponent) {
        if (client.level == null || !bot.swinging || (clientTicks - lastBotSwingTick) <= 5) {
            return null;
        }

        if (lockedOpponent != null && lockedOpponent.isAlive() && !isBotEntity(lockedOpponent)) {
            if (bot.distanceTo(lockedOpponent) <= 3.85 && lockedOpponent.hurtTime > 0) {
                lastBotSwingTick = clientTicks;
                return lockedOpponent;
            }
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

    private void onBotHitOpponent(Minecraft client, Player bot, Player opponent, boolean isBotFalling) {
        double dist = bot.distanceTo(opponent);

        // Shielding on hit: <= 2.3 blocks -> 70% chance for 1s (20 ticks); 2.5 - 3.0 blocks -> 8 ticks
        if (dist <= 2.3 && RANDOM.nextFloat() < 0.70F) {
            startBotForcedShield(client, bot, 20);
        } else if (dist >= 2.5 && dist <= 3.0 && RANDOM.nextFloat() < 0.45F) {
            startBotForcedShield(client, bot, 8);
        }

        botHitCounter++;
        if (cobwebEnabled && botHitCounter >= nextHitwebThreshold && pendingHitwebTicks < 0 && dist <= 4.0) {
            botHitCounter = 0;
            nextHitwebThreshold = randomRange(4, 9);
            if (canUseCobwebByConservation(CobwebType.HITWEB)) {
                pendingHitwebTicks = randomRange(3, 6);
                pendingHitwebBehindDown = RANDOM.nextBoolean();
            }
        }

        if (critEnabled && isBotFalling && (clientTicks - lastCritHitTick) > 4) {
            lastCritHitTick = clientTicks;
            sendCommand(client, "player " + botName + " unsprint");
            sendCommand(client, "player " + botName + " attack once");
        }

        if (aggroEnabled && (clientTicks - lastBotSwingTick) >= 0) {
            sendCommand(client, "player " + botName + " attack once");
        }

        if (!strafeEnabled) {
            return;
        }

        if (isHoldingFood(opponent)) {
            sendCommand(client, "player " + botName + " jump once");
            return;
        }

        if (strafeTicksRemaining <= 0 && isAllowedStrafeHand(opponent)) {
            triggerStrafe();
        }
    }

    private void scanBotHotbarCobwebs(Player bot) {
        boolean foundVisibleWeb = false;
        int visibleTotal = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.COBWEB)) {
                foundVisibleWeb = true;
                trackedCobwebSlots.put(i + 1, stack.getCount());
                visibleTotal += stack.getCount();
            }
        }
        if (foundVisibleWeb) {
            fallbackCobwebCount = visibleTotal;
        }
    }

    private int getEffectiveCobwebCount() {
        int tracked = 0;
        for (int count : trackedCobwebSlots.values()) {
            tracked += Math.max(0, count);
        }
        if (tracked > 0) {
            return tracked;
        }
        return fallbackCobwebCount;
    }

    private int consumeOneCobweb(Player bot) {
        if (getEffectiveCobwebCount() <= 0) {
            return -1;
        }

        for (Map.Entry<Integer, Integer> entry : trackedCobwebSlots.entrySet()) {
            if (entry.getValue() > 0) {
                int next = entry.getValue() - 1;
                if (next <= 0) {
                    trackedCobwebSlots.remove(entry.getKey());
                } else {
                    entry.setValue(next);
                }
                fallbackCobwebCount = Math.max(0, fallbackCobwebCount - 1);
                return entry.getKey();
            }
        }

        fallbackCobwebCount = Math.max(0, fallbackCobwebCount - 1);
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.COBWEB)) {
                return i + 1;
            }
        }
        return 4;
    }

    private int findHotbarSlot(Player bot, java.util.function.Predicate<ItemStack> matcher) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && matcher.test(stack)) {
                return i + 1;
            }
        }
        return -1;
    }

    private boolean isGoldenApple(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE));
    }

    private boolean isHoldingGoldenApple(Player player) {
        return isGoldenApple(player.getMainHandItem()) || isGoldenApple(player.getOffhandItem());
    }

    private boolean isShielding(Player player) {
        return player.isBlocking()
            || (player.getMainHandItem().getItem() instanceof ShieldItem && player.isUsingItem());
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
        return lookVec.dot(toTarget) > 0.88 && viewer.hasLineOfSight(target);
    }

    private boolean isHoldingFood(Player player) {
        ItemStack mainHand = player.getMainHandItem();
        return !mainHand.isEmpty() && mainHand.has(DataComponents.FOOD);
    }

    private boolean isAllowedStrafeHand(Player target) {
        ItemStack mainHand = target.getMainHandItem();
        if (mainHand.isEmpty()) {
            return true;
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
                pendingStrafeStopCommand = "player " + botName + " move";
                strafeTicksRemaining = randomRange(2, 5);
            }
            case 1 -> {
                sendCommand(client, "player " + botName + " move right");
                pendingStrafeStopCommand = "player " + botName + " move";
                strafeTicksRemaining = randomRange(2, 5);
            }
            case 2 -> {
                sendCommand(client, "player " + botName + " jump once");
                pendingStrafeStopCommand = null;
                strafeTicksRemaining = 0;
            }
            case 3 -> {
                sendCommand(client, "player " + botName + " move backward");
                pendingStrafeStopCommand = "player " + botName + " move";
                strafeTicksRemaining = randomRange(2, 4);
            }
            case 4 -> {
                sendCommand(client, "player " + botName + " sneak");
                sendCommand(client, "player " + botName + " jump once");
                pendingStrafeStopCommand = "player " + botName + " unsneak";
                strafeTicksRemaining = randomRange(2, 4);
            }
        }
    }

    private static void stopAnklesBreaker(Minecraft client) {
        if (anklesTicksRemaining > 0 || anklesMoveDir != null) {
            anklesTicksRemaining = 0;
            anklesMoveDir = null;
            if (client != null && client.player != null) {
                sendCommand(client, "player " + botName + " move");
            }
        }
    }

    private static void clearWebCombatStates(Minecraft client) {
        if (webJumpLeftActive && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " jump");
            sendCommand(client, "player " + botName + " move");
        }
        if (superSpacingMode && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " move");
        }
        webJumpLeftActive = false;
        superSpacingMode = false;
        superSpacingBacking = false;
        pendingHitwebTicks = -1;
        pendingStunWeb = false;
    }

    private static void stopContinuousJump(Minecraft client) {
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

    private static void cancelStrafe(Minecraft client) {
        if (pendingStrafeStopCommand != null && client != null && client.player != null) {
            sendCommand(client, pendingStrafeStopCommand);
        }
        pendingStrafeStopCommand = null;
        strafeTicksRemaining = 0;
    }

    private static void sendCommand(Minecraft client, String commandWithoutSlash) {
        if (client != null && client.getConnection() != null) {
            client.getConnection().sendCommand(commandWithoutSlash);
        }
    }

    private int randomRange(int min, int max) {
        return RANDOM.nextInt((max - min) + 1) + min;
    }

    private static class BotSettingsScreen extends Screen {

        protected BotSettingsScreen() {
            super(Component.literal("Bot Combat Settings"));
        }

        @Override
        protected void init() {
            Map<String, Boolean> snapshot = getSettingsSnapshot();
            int y = 40;
            for (Map.Entry<String, Boolean> entry : snapshot.entrySet()) {
                String key = entry.getKey();
                boolean state = entry.getValue();
                Component label = Component.literal(key + " : " + (state ? "§atrue" : "§cfalse"));
                this.addRenderableWidget(
                    Button.builder(label, btn -> {
                        boolean next = !getSettingsSnapshot().getOrDefault(key, false);
                        setSettingByName(key, next, Minecraft.getInstance());
                        btn.setMessage(Component.literal(key + " : " + (next ? "§atrue" : "§cfalse")));
                    })
                    .bounds(this.width / 2 - 100, y, 200, 20)
                    .build()
                );
                y += 24;
            }
        }

        @Override
        public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            this.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
            guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, 16, 0xFFFFFF);
            guiGraphics.drawCenteredString(this.font, Component.literal("Target Bot: " + botName), this.width / 2, 28, 0xAAAAAA);
            super.render(guiGraphics, mouseX, mouseY, partialTick);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
