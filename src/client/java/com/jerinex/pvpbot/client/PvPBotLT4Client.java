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
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class PvPBotLT4Client implements ClientModInitializer {

    // 7.127 blocks/sec at 20 TPS -> 7.127 / 20.0 = 0.35635 base movement_speed
    private static final double FORWARD_SPEED_7127_BASE = 7.127 / 20.0;
    private static final double DEFAULT_MOVEMENT_SPEED_BASE = 0.10;

    private static boolean strafeEnabled = false;
    private static boolean critEnabled = false;
    private static boolean spacingEnabled = false;
    private static boolean stunEnabled = false;
    private static boolean aggroEnabled = false;
    private static boolean cobwebEnabled = false;
    private static boolean jumpResetEnabled = false;
    private static boolean dodgeWebEnabled = false;
    private static boolean anklesEnabled = false;
    private static boolean blocksEnabled = false;
    private static boolean jumpCopyEnabled = false;
    private static boolean hitSelectEnabled = false;
    private static boolean headWebbingEnabled = false;
    private static boolean webBubbleEnabled = false;
    private static boolean windChargesEnabled = false;
    private static boolean spearEnabled = false;
    private static boolean pearlAggroEnabled = false;

    private static String botName = "Bot";
    private static UUID lockedOpponentUuid = null;
    private static final Set<UUID> aggressiveOpponents = new HashSet<>();

    // Temporary cobweb timers (1.2s = 24 ticks)
    private static final List<TimedCobweb> timedCobwebs = new ArrayList<>();

    private record TimedCobweb(BlockPos pos, int ticksRemaining) {
    }

    // Forward speed cap state
    private static boolean forwardSpeed7127Active = false;
    private static int forwardSpeedHoldTicks = 0;

    // PearlAggro state
    private static int pearlAggroCooldownTicks = 0;
    private static boolean botPearlInFlight = false;
    private static int botPearlFlightTicks = 0;
    private static boolean botPearlJumpedOnLanding = false;

    // Hitselect state
    private static final int HITSELECT_COOLDOWN_TICKS = 200;
    private static final int HITSELECT_WINDOW_TICKS = 40;
    private static int hitSelectCooldownRemaining = 0;
    private static int hitSelectWindowRemaining = 0;
    private static boolean hitSelectHoldingAttack = false;
    private static final Set<UUID> hitSelectSeenOpponents = new HashSet<>();

    // Headwebbing & pressure plate trap
    private static final int HEADWEBBING_COOLDOWN_TICKS = 60;
    private static int headWebbingCooldownRemaining = 0;
    private static int pressurePlateTrapCooldown = 0;
    private static boolean sneakingForHeadweb = false;
    private static float prevOpponentHealth = -1.0F;

    // WebBubble state
    private static final int WEBBUBBLE_COOLDOWN_TICKS = 200;
    private static int webBubbleCooldownRemaining = 0;
    private static int webBubblePhase = 0;
    private static int webBubblePhaseTicks = 0;
    private static BlockPos webBubbleTargetBlock = null;

    // Eating sound illusion state
    private static int foodEatSoundTicks = 0;

    // WindCharge & Spear tech state
    private static final int WINDCHARGE_TECH_COOLDOWN_TICKS = 100;
    private static final int SPEAR_TECH_COOLDOWN_TICKS = 100;
    private static int windChargeTechCooldownRemaining = 0;
    private static int spearTechCooldownRemaining = 0;
    private static int lowHpAutoFoodCooldown = 0;
    private static boolean spearAttackSpeedApplied = false;

    private static int windChargeTechStep = 0;
    private static int windChargeHotbarSlot = -1;
    private static int windChargeHoldGappleTicks = 0;
    private static int windChargeStrafeTicks = 0;
    private static int pendingPostWindChargeSpearTicks = -1;

    private static int spearTechStep = 0;
    private static int spearHoldTicksElapsed = 0;
    private static int spearActiveSlot = -1;
    private static int spearReturnFoodSlot = -1;

    private static int postCobwebAttackSuppressTicks = 0;

    // Strafe & post-hit tap-back states
    private static int strafeTicksRemaining = 0;
    private static String strafeSideDir = null;
    private static boolean strafeForwardActive = false;
    private static int postHitBackStep = 0;

    // Spin around opponent state (3-5 seconds = 60-100 ticks: jump continuous + move left)
    private static int spinTicksRemaining = 0;
    private static int spinCooldownTicks = 40;
    private static boolean spinJumping = false;

    // Un-surround backward step state
    private static int surroundEscapeTicks = 0;
    private static int surroundEscapeCooldown = 0;
    private static String surroundEscapeSideDir = null;

    // Controlled jump & upgraded aggro states (no forward spam)
    private static boolean continuousJumpingForRunner = false;
    private static boolean continuousJumpingForFood = false;
    private static boolean continuousJumpingForAggro = false;
    private static int aggroActiveTicks = 0;
    private static int aggroCooldownTicks = 0;
    private static String aggroSideMoveDir = null;
    private static int idleJumpCooldownTicks = 0;
    private static boolean webJumpLeftActive = false;
    private static boolean superSpacingMode = false;
    private static boolean superSpacingBacking = false;

    // Dodgeweb state
    private static int dodgeMoveTicksRemaining = 0;
    private static boolean dodgeMovingLeft = false;
    private static boolean dodgeMovingRight = false;
    private static int dodgeCooldownTicks = 0;

    // Counter-web / windcharge state (without water escape)
    private static final int WEB_COUNTER_COOLDOWN_TICKS = 100;
    private static int webCounterCooldownRemaining = 0;
    private static int pendingCounterCobTicks = -1;
    private static int pendingWindChargeStep = 0;
    private static int pendingWindChargeSlot = -1;

    // Ankles breaker & random WASD juke state
    private static int anklesTicksRemaining = 0;
    private static int anklesCooldownTicks = 0;
    private static String anklesMoveDir = null;
    private static int randomWasdTicksRemaining = 0;
    private static int randomWasdCooldownTicks = 25;

    // Spacing / low-HP cobweb + gapple retreat state
    private static final int SPACING_COOLDOWN_TICKS = 400;
    private static int spacingCooldownRemaining = 0;
    private static int cobwebDelayTicks = -1;
    private static boolean spacingRetreatingWithGapple = false;
    private static int gappleRetreatTicks = 0;

    // Blocks module state
    private static final int STACKED_BLOCK_COOLDOWN_TICKS = 100;
    private static int blockActionCooldown = 0;
    private static int stackedBlockCooldownRemaining = 0;
    private static BlockPos pendingStackedTopPos = null;
    private static String pendingStackedBlockId = null;
    private static int pendingStackedTopTicks = -1;
    private static int fallbackBlockCount = 64;

    // Cobweb, hitweb & stunweb state
    private static final Map<Integer, Integer> trackedCobwebSlots = new HashMap<>();
    private static int estimatedOpponentCobwebs = 64;
    private static int cobwebCooldownTicks = 0;
    private static int closeCobwebCooldownTicks = 0;
    private static int botHitCounter = 0;
    private static int nextHitwebThreshold = 6;
    private static int pendingHitwebTicks = -1;
    private static boolean pendingHitwebBehindDown = false;
    private static boolean pendingStunWeb = false;
    private static boolean prevOpponentOnGround = true;

    // Bot shielding state
    private static boolean botForcedShieldActive = false;
    private static int botShieldHoldTicks = 0;
    private static int botShieldCooldownTicks = 0;
    private static int lastShieldJumpTick = -100;

    // Jumpreset state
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
        SPACING_LOW_HP,
        HEADWEBBING,
        WEBBUBBLE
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
        stopAggroMovement(client);
        stopSpinAround(client);
        stopSurroundEscape(client);
        clearWebCombatStates(client);
        stopBotForcedShield(client);
        stopAnklesBreaker(client);
        stopRandomWasd(client);
        resetForwardSpeedCap(client);
        clearSpearAttackSpeed(client);
        timedCobwebs.clear();
        pearlAggroCooldownTicks = 0;
        botPearlInFlight = false;
        botPearlFlightTicks = 0;
        botPearlJumpedOnLanding = false;
        postHitBackStep = 0;
        closeCobwebCooldownTicks = 0;
        if (sneakingForHeadweb && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " unsneak");
        }
        sneakingForHeadweb = false;
        webBubbleCooldownRemaining = 0;
        webBubblePhase = 0;
        webBubblePhaseTicks = 0;
        webBubbleTargetBlock = null;
        foodEatSoundTicks = 0;
        windChargeTechCooldownRemaining = 0;
        spearTechCooldownRemaining = 0;
        lowHpAutoFoodCooldown = 0;
        windChargeTechStep = 0;
        windChargeHotbarSlot = -1;
        windChargeHoldGappleTicks = 0;
        windChargeStrafeTicks = 0;
        pendingPostWindChargeSpearTicks = -1;
        spearTechStep = 0;
        spearHoldTicksElapsed = 0;
        spearActiveSlot = -1;
        spearReturnFoodSlot = -1;
        hitSelectCooldownRemaining = 0;
        hitSelectWindowRemaining = 0;
        hitSelectHoldingAttack = false;
        hitSelectSeenOpponents.clear();
        headWebbingCooldownRemaining = 0;
        pressurePlateTrapCooldown = 0;
        prevOpponentHealth = -1.0F;
        postCobwebAttackSuppressTicks = 0;
        aggroActiveTicks = 0;
        aggroCooldownTicks = 0;
        aggroSideMoveDir = null;
        idleJumpCooldownTicks = 0;
        dodgeMoveTicksRemaining = 0;
        dodgeMovingLeft = false;
        dodgeMovingRight = false;
        dodgeCooldownTicks = 0;
        webCounterCooldownRemaining = 0;
        pendingCounterCobTicks = -1;
        pendingWindChargeStep = 0;
        pendingWindChargeSlot = -1;
        blockActionCooldown = 0;
        stackedBlockCooldownRemaining = 0;
        pendingStackedTopPos = null;
        pendingStackedBlockId = null;
        pendingStackedTopTicks = -1;
        fallbackBlockCount = 64;
        botShieldCooldownTicks = 0;
        aggressiveOpponents.clear();
        if (spacingRetreatingWithGapple && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " move");
        }
        spacingRetreatingWithGapple = false;
        gappleRetreatTicks = 0;
        cobwebDelayTicks = -1;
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
        estimatedOpponentCobwebs = 64;
        botHitCounter = 0;
        nextHitwebThreshold = randomRange(4, 9);
        prevOpponentOnGround = true;
        prevBotHealth = -1.0F;
        clientTicks = 0;
        lastBotSwingTick = -100;
        lastCritHitTick = -100;
        lastShieldJumpTick = -100;
    }

    private static Map<String, Boolean> getSettingsSnapshot() {
        Map<String, Boolean> map = new LinkedHashMap<>();
        map.put("strafe", strafeEnabled);
        map.put("crit", critEnabled);
        map.put("spacing", spacingEnabled);
        map.put("stun", stunEnabled);
        map.put("aggro", aggroEnabled);
        map.put("cobweb", cobwebEnabled);
        map.put("jumpreset", jumpResetEnabled);
        map.put("dodgeweb", dodgeWebEnabled);
        map.put("ankles", anklesEnabled);
        map.put("blocks", blocksEnabled);
        map.put("jumpcopy", jumpCopyEnabled);
        map.put("hitselect", hitSelectEnabled);
        map.put("headwebbing", headWebbingEnabled);
        map.put("webubble", webBubbleEnabled);
        map.put("windcharges", windChargesEnabled);
        map.put("spear", spearEnabled);
        map.put("pearlaggro", pearlAggroEnabled);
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
                    sendCommand(client, "player " + botName + " move");
                }
            }
            case "stun" -> stunEnabled = val;
            case "aggro" -> {
                aggroEnabled = val;
                if (!val) {
                    stopAggroMovement(client);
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
            case "blocks" -> {
                blocksEnabled = val;
                if (!val) {
                    pendingStackedTopPos = null;
                    pendingStackedBlockId = null;
                    pendingStackedTopTicks = -1;
                }
            }
            case "jumpcopy" -> jumpCopyEnabled = val;
            case "hitselect" -> {
                hitSelectEnabled = val;
                if (!val) {
                    hitSelectHoldingAttack = false;
                    hitSelectWindowRemaining = 0;
                }
            }
            case "headwebbing" -> {
                headWebbingEnabled = val;
                if (!val) {
                    headWebbingCooldownRemaining = 0;
                }
            }
            case "webubble" -> {
                webBubbleEnabled = val;
                if (!val) {
                    webBubblePhase = 0;
                    webBubblePhaseTicks = 0;
                    webBubbleTargetBlock = null;
                }
            }
            case "windcharges" -> {
                windChargesEnabled = val;
                if (!val) {
                    windChargeTechStep = 0;
                    windChargeHotbarSlot = -1;
                    windChargeHoldGappleTicks = 0;
                    windChargeStrafeTicks = 0;
                    pendingPostWindChargeSpearTicks = -1;
                }
            }
            case "spear" -> {
                spearEnabled = val;
                if (!val) {
                    spearTechStep = 0;
                    spearHoldTicksElapsed = 0;
                    spearActiveSlot = -1;
                    pendingPostWindChargeSpearTicks = -1;
                    clearSpearAttackSpeed(client);
                }
            }
            case "pearlaggro" -> {
                pearlAggroEnabled = val;
                if (!val) {
                    botPearlInFlight = false;
                    botPearlFlightTicks = 0;
                    botPearlJumpedOnLanding = false;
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
                    .then(ClientCommandManager.literal("pearlaggro")
                        .then(ClientCommandManager.literal("true")
                            .executes(ctx -> {
                                setSettingByName("pearlaggro", true, Minecraft.getInstance());
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §7pearlaggro: §aENABLED §8(Target: §f" + botName + "§8)"
                                ));
                                return 1;
                            })
                        )
                        .then(ClientCommandManager.literal("false")
                            .executes(ctx -> {
                                setSettingByName("pearlaggro", false, Minecraft.getInstance());
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§8[§bBot§8] §7pearlaggro: §cDISABLED"
                                ));
                                return 1;
                            })
                        )
                    )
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
                    .then(ClientCommandManager.literal("setting")
                        .then(toggleBranch("strafe", val -> setSettingByName("strafe", val, Minecraft.getInstance())))
                        .then(toggleBranch("crit", val -> setSettingByName("crit", val, Minecraft.getInstance())))
                        .then(toggleBranch("spacing", val -> setSettingByName("spacing", val, Minecraft.getInstance())))
                        .then(toggleBranch("stun", val -> setSettingByName("stun", val, Minecraft.getInstance())))
                        .then(toggleBranch("aggro", val -> setSettingByName("aggro", val, Minecraft.getInstance())))
                        .then(toggleBranch("cobweb", val -> setSettingByName("cobweb", val, Minecraft.getInstance())))
                        .then(toggleBranch("jumpreset", val -> setSettingByName("jumpreset", val, Minecraft.getInstance())))
                        .then(toggleBranch("dodgeweb", val -> setSettingByName("dodgeweb", val, Minecraft.getInstance())))
                        .then(toggleBranch("ankles", val -> setSettingByName("ankles", val, Minecraft.getInstance())))
                        .then(toggleBranch("blocks", val -> setSettingByName("blocks", val, Minecraft.getInstance())))
                        .then(toggleBranch("jumpcopy", val -> setSettingByName("jumpcopy", val, Minecraft.getInstance())))
                        .then(toggleBranch("hitselect", val -> setSettingByName("hitselect", val, Minecraft.getInstance())))
                        .then(toggleBranch("headwebbing", val -> setSettingByName("headwebbing", val, Minecraft.getInstance())))
                        .then(toggleBranch("webubble", val -> setSettingByName("webubble", val, Minecraft.getInstance())))
                        .then(toggleBranch("windcharges", val -> setSettingByName("windcharges", val, Minecraft.getInstance())))
                        .then(toggleBranch("spear", val -> setSettingByName("spear", val, Minecraft.getInstance())))
                        .then(toggleBranch("pearlaggro", val -> setSettingByName("pearlaggro", val, Minecraft.getInstance())))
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
                    .then(ClientCommandManager.literal("name")
                        .then(ClientCommandManager.argument("botname", StringArgumentType.word())
                            .executes(ctx -> {
                                botName = StringArgumentType.getString(ctx, "botname");
                                lockedOpponentUuid = null;
                                sneakingForHeadweb = false;
                                webBubblePhase = 0;
                                webBubblePhaseTicks = 0;
                                webBubbleTargetBlock = null;
                                foodEatSoundTicks = 0;
                                windChargeTechStep = 0;
                                windChargeHotbarSlot = -1;
                                windChargeHoldGappleTicks = 0;
                                windChargeStrafeTicks = 0;
                                pendingPostWindChargeSpearTicks = -1;
                                spearTechStep = 0;
                                spearHoldTicksElapsed = 0;
                                spearActiveSlot = -1;
                                spearAttackSpeedApplied = false;
                                aggroActiveTicks = 0;
                                aggroCooldownTicks = 0;
                                aggroSideMoveDir = null;
                                continuousJumpingForAggro = false;
                                spinTicksRemaining = 0;
                                spinJumping = false;
                                surroundEscapeTicks = 0;
                                surroundEscapeSideDir = null;
                                postHitBackStep = 0;
                                botPearlInFlight = false;
                                botPearlFlightTicks = 0;
                                botPearlJumpedOnLanding = false;
                                forwardSpeed7127Active = false;
                                forwardSpeedHoldTicks = 0;
                                hitSelectSeenOpponents.clear();
                                hitSelectHoldingAttack = false;
                                hitSelectWindowRemaining = 0;
                                headWebbingCooldownRemaining = 0;
                                pressurePlateTrapCooldown = 0;
                                prevOpponentHealth = -1.0F;
                                postCobwebAttackSuppressTicks = 0;
                                trackedCobwebSlots.clear();
                                fallbackBlockCount = 64;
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

            triggerStrafe(target instanceof Player tp ? tp : null);
            return InteractionResult.PASS;
        });
    }

    private void registerTickLoop() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.level == null) {
                return;
            }

            clientTicks++;

            if (spacingCooldownRemaining > 0) spacingCooldownRemaining--;
            if (cobwebCooldownTicks > 0) cobwebCooldownTicks--;
            if (closeCobwebCooldownTicks > 0) closeCobwebCooldownTicks--;
            if (webCounterCooldownRemaining > 0) webCounterCooldownRemaining--;
            if (hitSelectCooldownRemaining > 0) hitSelectCooldownRemaining--;
            if (headWebbingCooldownRemaining > 0) headWebbingCooldownRemaining--;
            if (pressurePlateTrapCooldown > 0) pressurePlateTrapCooldown--;
            if (webBubbleCooldownRemaining > 0) webBubbleCooldownRemaining--;
            if (windChargeTechCooldownRemaining > 0) windChargeTechCooldownRemaining--;
            if (spearTechCooldownRemaining > 0) spearTechCooldownRemaining--;
            if (pearlAggroCooldownTicks > 0) pearlAggroCooldownTicks--;
            if (lowHpAutoFoodCooldown > 0) lowHpAutoFoodCooldown--;
            if (postCobwebAttackSuppressTicks > 0) postCobwebAttackSuppressTicks--;
            if (aggroCooldownTicks > 0) aggroCooldownTicks--;
            if (spinCooldownTicks > 0) spinCooldownTicks--;
            if (surroundEscapeCooldown > 0) surroundEscapeCooldown--;
            if (idleJumpCooldownTicks > 0) idleJumpCooldownTicks--;
            if (foodBuffCooldownTicks > 0) foodBuffCooldownTicks--;
            if (dodgeCooldownTicks > 0) dodgeCooldownTicks--;
            if (anklesCooldownTicks > 0) anklesCooldownTicks--;
            if (blockActionCooldown > 0) blockActionCooldown--;
            if (stackedBlockCooldownRemaining > 0) stackedBlockCooldownRemaining--;
            if (botShieldCooldownTicks > 0) botShieldCooldownTicks--;

            tickTimedCobwebs(client);
            tickForwardSpeed7127(client);

            Player bot = findBotEntity(client);
            if (bot == null || !bot.isAlive() || isRealPlayer(bot)) {
                return;
            }

            boolean botTouchingCobweb = isEntityTouchingAnyCobweb(client.level, bot);
            Player opponent = findLockedOpponent(client, bot);
            boolean botTookDamage = bot.hurtTime > 0 || (prevBotHealth >= 0 && bot.getHealth() < prevBotHealth - 0.01F);
            prevBotHealth = bot.getHealth();

            // Tick active strafe window and post-hit ground tap-back
            tickStrafeAndTapBack(client, bot);

            // Fast spear attack speed while holding a spear; reset when not holding a spear
            syncSpearAttackSpeedAttribute(client, bot);

            // Eating illusion sound cycle whenever bot holds food
            tickFoodEatingSoundIllusion(client, bot);

            // Automatic best-food equip when bot is at 3 hearts (6.0F) or lower
            if (bot.getHealth() <= 6.0F && lowHpAutoFoodCooldown <= 0
                && windChargeTechStep == 0 && spearTechStep == 0 && webBubblePhase == 0) {
                if (!isHoldingFood(bot)) {
                    int bestFoodSlot = findBestFoodHotbarSlot(bot);
                    if (bestFoodSlot != -1) {
                        lowHpAutoFoodCooldown = 12;
                        sendCommand(client, "player " + botName + " hotbar " + bestFoodSlot);
                    }
                }
            }

            tickWindChargeAndSpearTechs(client, bot, botTouchingCobweb);

            if (isHoldingGoldenApple(bot)
                && windChargeTechStep == 0 && spearTechStep == 0 && webBubblePhase == 0) {
                handleHoldingGappleTechs(client, bot);
            }

            handleAutomaticFoodBuffs(client, bot);
            scanBotInventoryCobwebs(bot);
            if (opponent != null && opponent.getMainHandItem().is(Items.COBWEB)) {
                estimatedOpponentCobwebs = Math.max(opponent.getMainHandItem().getCount(), estimatedOpponentCobwebs);
            }

            trackAggressivePlayers(client, bot);

            boolean oppTookDamage = false;
            if (opponent != null && opponent.isAlive()) {
                oppTookDamage = opponent.hurtTime > 0 || (prevOpponentHealth >= 0 && opponent.getHealth() < prevOpponentHealth - 0.01F);
                prevOpponentHealth = opponent.getHealth();
            } else {
                prevOpponentHealth = -1.0F;
            }

            boolean isBotFalling = !bot.onGround() && bot.getDeltaMovement().y < -0.04;
            boolean oppTouchingCobweb = opponent != null && opponent.isAlive() && isEntityTouchingAnyCobweb(client.level, opponent);
            boolean oppHeadWebbed = opponent != null && opponent.isAlive() && isOpponentHeadWebbed(client.level, opponent);

            if (postCobwebAttackSuppressTicks > 0) {
                sendCommand(client, "player " + botName + " attack");
            }

            // Counter-web / windcharge in cobweb (no water-bucket head-water escape)
            tickCobwebCounterWithoutWater(client, bot, opponent, botTouchingCobweb);
            tickPendingCounterCob(client, bot, opponent);
            tickPendingWindCharge(client, bot, botTouchingCobweb);

            // PearlAggro tick & thrown pearl tracking
            if (pearlAggroEnabled) {
                handlePearlAggro(client, bot, opponent, botTouchingCobweb);
            } else {
                botPearlInFlight = false;
                botPearlFlightTicks = 0;
                botPearlJumpedOnLanding = false;
            }

            // Delayed hitweb (3-6 ticks after hit)
            if (pendingHitwebTicks > 0) {
                pendingHitwebTicks--;
                if (pendingHitwebTicks == 0 && webBubblePhase == 0) {
                    if (cobwebEnabled && getEffectiveCobwebCount(bot) > 0
                        && opponent != null && opponent.isAlive() && isInCobwebRange(bot, opponent)) {
                        BlockPos targetPos = getBehindOpponentPos(opponent, pendingHitwebBehindDown);
                        executeCob(client, bot, opponent, targetPos, CobwebType.HITWEB);
                    }
                }
            }

            // Spacing cobweb delay: 3 ticks after bot gets hit under heavy low-HP trade
            if (cobwebDelayTicks > 0) {
                cobwebDelayTicks--;
                if (cobwebDelayTicks == 0 && webBubblePhase == 0) {
                    executeCobwebAndGappleRetreat(client, bot, opponent);
                }
            }

            // Gapple retreat timer (moves backward while holding gapple)
            if (spacingRetreatingWithGapple) {
                gappleRetreatTicks--;
                boolean stillHoldingGapple = isHoldingGoldenApple(bot);
                if (!stillHoldingGapple || gappleRetreatTicks <= 0 || bot.getHealth() >= bot.getMaxHealth() - 0.5F) {
                    spacingRetreatingWithGapple = false;
                    gappleRetreatTicks = 0;
                    sendCommand(client, "player " + botName + " move");
                }
            }

            // WebBubble logic
            if (webBubbleEnabled || webBubblePhase > 0) {
                handleWebBubbleLogic(client, bot, opponent, botTookDamage);
                if (webBubblePhase > 0) {
                    return;
                }
            }

            // Headwebbed opponent interactions
            if (oppHeadWebbed && opponent != null && opponent.isAlive()) {
                double oppDist = bot.distanceTo(opponent);
                if (oppDist <= 3.2) {
                    String oppName = opponent.getName().getString();
                    sendCommand(client, "player " + botName + " look upon " + oppName + " feet");
                }
                if (oppDist <= 4.0) {
                    sneakingForHeadweb = true;
                    sendCommand(client, "player " + botName + " sneak");
                    tryHeadwebPressurePlateTrap(client, bot, opponent);
                } else if (sneakingForHeadweb) {
                    sneakingForHeadweb = false;
                    sendCommand(client, "player " + botName + " unsneak");
                }
            } else if (sneakingForHeadweb) {
                sneakingForHeadweb = false;
                sendCommand(client, "player " + botName + " unsneak");
            }

            if (botTookDamage && anklesTicksRemaining > 0) {
                stopAnklesBreaker(client);
            }

            // Headwebbing
            if (headWebbingEnabled && oppTookDamage && headWebbingCooldownRemaining <= 0
                && opponent != null && opponent.isAlive()
                && bot.distanceTo(opponent) <= 4.0
                && !isHoldingFood(bot)
                && getEffectiveCobwebCount(bot) > 0) {
                tryHeadWebbing(client, bot, opponent);
            }

            // Low-HP (<= 4 hearts = 8.0F) close-range (2-4 blocks) cobweb inside opp (60% chance, 1.2s = 24 ticks)
            if (opponent != null && opponent.isAlive() && closeCobwebCooldownTicks <= 0 && getEffectiveCobwebCount(bot) > 0) {
                double dist = bot.distanceTo(opponent);
                if (opponent.getHealth() <= 8.0F && dist >= 2.0 && dist <= 4.0) {
                    closeCobwebCooldownTicks = 26;
                    if (RANDOM.nextFloat() < 0.60F) {
                        tryPlaceLowHpInsideCobweb(client, bot, opponent);
                    }
                }
            }

            // Close-range (2-4 blocks) opponent on cobweb -> 30% chance to cobweb opp without overwriting existing cobweb
            if (opponent != null && opponent.isAlive() && oppTouchingCobweb && closeCobwebCooldownTicks <= 0 && getEffectiveCobwebCount(bot) > 0) {
                double dist = bot.distanceTo(opponent);
                if (dist >= 2.0 && dist <= 4.0) {
                    closeCobwebCooldownTicks = 20;
                    if (RANDOM.nextFloat() < 0.30F) {
                        tryPlaceOpponentCobwebWithoutOverwrite(client, bot, opponent);
                    }
                }
            }

            // Hitselect logic
            handleHitSelectLogic(client, bot, opponent, botTookDamage, botTouchingCobweb);

            // Jumpcopy logic
            if (jumpCopyEnabled && opponent != null && opponent.isAlive()) {
                if (!opponent.onGround() && bot.distanceTo(opponent) <= 2.3) {
                    sendCommand(client, "player " + botName + " jump once");
                }
            }

            // Controlled idle opponent jump
            handleIdleOpponentJump(client, bot, opponent);

            // Spin around opponent (3-5 seconds = 60-100 ticks: jump continuous + move left; stops if opp runs or eats)
            handleSpinAroundOpponent(client, bot, opponent);

            // Step backward if surrounded by cobwebs until not surrounded
            handleSurroundBackwardStep(client, bot);

            // Upgraded aggro (lateral + jump, no forward spam)
            if (aggroEnabled) {
                handleUpgradedAggro(client, bot, opponent, oppTouchingCobweb);
            } else if (aggroActiveTicks > 0 || continuousJumpingForAggro) {
                stopAggroMovement(client);
            }

            // Dodgeweb setting
            if (dodgeWebEnabled) {
                handleDodgeWeb(client, bot, botTookDamage);
            }

            // Ankles / jukes + random WASD movement
            if (anklesEnabled) {
                handleAnklesAndJukes(client, bot, opponent, botTookDamage);
            }
            handleRandomWasdMovement(client, bot);

            // Blocks setting
            if (blocksEnabled) {
                handleBlocksLogic(client, bot, opponent, botTookDamage);
            }

            // Jumpreset
            if (jumpResetEnabled) {
                float chance = bot.getHealth() <= 5.0F ? 0.50F : 0.60F;
                if (botTookDamage && pendingJumpResetTicks < 0 && RANDOM.nextFloat() < chance) {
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

            // Shielding & use actions
            if (oppTouchingCobweb) {
                if (opponent != null && bot.distanceTo(opponent) <= 4.0 && !isHoldingFood(bot)) {
                    sendCommand(client, "player " + botName + " use");
                }
                maintainCobwebDistance(client, bot, opponent);
            } else {
                handleBotShieldingLogic(client, bot, opponent, botTookDamage);
                if (!botForcedShieldActive && !isHoldingFood(bot) && opponent != null && opponent.isAlive()) {
                    boolean oppHoldingFood = isHoldingFood(opponent);
                    boolean oppRunningAway = isOpponentRunningAway(opponent, bot);

                    if (oppHoldingFood || oppRunningAway) {
                        sendCommand(client, "player " + botName + " use");
                    }
                }
            }

            // Detect opponent jumping toward bot for predicted jump cobweb
            if (cobwebEnabled && getEffectiveCobwebCount(bot) > 0 && opponent != null && opponent.isAlive()) {
                boolean justJumped = prevOpponentOnGround && !opponent.onGround() && opponent.getDeltaMovement().y > 0.05;
                prevOpponentOnGround = opponent.onGround();

                if (justJumped && cobwebCooldownTicks <= 0 && isInCobwebRange(bot, opponent)) {
                    Vec3 toBot = bot.position().subtract(opponent.position());
                    Vec3 flatDir = new Vec3(toBot.x, 0, toBot.z).normalize();
                    Vec3 velFlat = new Vec3(opponent.getDeltaMovement().x, 0, opponent.getDeltaMovement().z);
                    boolean jumpingTowardBot = (velFlat.lengthSqr() > 0.002 && velFlat.normalize().dot(flatDir) > 0.45)
                        || flatDir.lengthSqr() > 0.01;

                    if (jumpingTowardBot) {
                        BlockPos behindPos = getBehindOpponentPos(opponent, RANDOM.nextBoolean());
                        executeCob(client, bot, opponent, behindPos, CobwebType.PREDICT_JUMP);
                    }
                }

                handleOpponentOnCobweb(client, bot, opponent);
            } else if (opponent != null && opponent.isAlive()) {
                prevOpponentOnGround = opponent.onGround();
                handleOpponentOnCobweb(client, bot, opponent);
            }

            // Falling crit mode
            if (critEnabled && isBotFalling && !hitSelectHoldingAttack && canAttackSafely()) {
                sendCommand(client, "player " + botName + " unsprint");
                if (opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 3.7 && (clientTicks - lastCritHitTick) >= 5) {
                    lastCritHitTick = clientTicks;
                    tryAttackWithShieldDrop(client, bot, false);
                }
            }

            // Detect bot landing a hit on locked opponent
            Player hitOpponent = detectBotHitOpponent(client, bot, opponent);
            if (hitOpponent != null) {
                lockedOpponentUuid = hitOpponent.getUUID();
                opponent = hitOpponent;
                onBotHitOpponent(client, bot, hitOpponent, isBotFalling);
            }

            // Spacing trigger on low-HP hit (gapple retreat only)
            if (spacingEnabled && botTookDamage && cobwebDelayTicks < 0 && !spacingRetreatingWithGapple && spacingCooldownRemaining <= 0) {
                if (opponent != null && opponent.isAlive() && isInCobwebRange(bot, opponent) && bot.getHealth() <= 8.0F && opponent.getHealth() > bot.getHealth()) {
                    if (getEffectiveCobwebCount(bot) > 0 && canUseCobwebByConservation(bot, CobwebType.SPACING_LOW_HP)) {
                        cobwebDelayTicks = 3;
                        spacingCooldownRemaining = SPACING_COOLDOWN_TICKS;
                    }
                }
            }

            if (!strafeEnabled) {
                stopContinuousJump(client);
                return;
            }

            if (opponent == null || !opponent.isAlive()) {
                stopContinuousJump(client);
                return;
            }

            double distance = bot.distanceTo(opponent);
            boolean holdingFood = isHoldingFood(opponent);
            boolean botOutOfOppVision = !isGenerallyFacing(opponent, bot);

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
                    if (blocksEnabled && blockActionCooldown <= 0) {
                        placeBoostBlockUnderBot(client, bot);
                    }
                } else if (continuousJumpingForFood) {
                    continuousJumpingForFood = false;
                    sendCommand(client, "player " + botName + " jump");
                }
                return;
            } else if (continuousJumpingForFood) {
                continuousJumpingForFood = false;
                sendCommand(client, "player " + botName + " jump");
            }

            if (distance >= 4.0 && distance <= 10.0 && botOutOfOppVision) {
                if (!continuousJumpingForRunner) {
                    continuousJumpingForRunner = true;
                    sendCommand(client, "player " + botName + " jump continuous");
                }
                if (blocksEnabled && blockActionCooldown <= 0) {
                    placeBoostBlockUnderBot(client, bot);
                }
            } else if (continuousJumpingForRunner) {
                continuousJumpingForRunner = false;
                sendCommand(client, "player " + botName + " jump");
            }
        });
    }

    private void enableForwardSpeed7127(Minecraft client, int holdTicks) {
        forwardSpeedHoldTicks = Math.max(forwardSpeedHoldTicks, holdTicks);
        if (!forwardSpeed7127Active) {
            forwardSpeed7127Active = true;
            sendCommand(client, "attribute " + botName + " minecraft:movement_speed base set " + String.format(Locale.ROOT, "%.5f", FORWARD_SPEED_7127_BASE));
        }
    }

    private void tickForwardSpeed7127(Minecraft client) {
        if (!forwardSpeed7127Active) {
            return;
        }
        forwardSpeedHoldTicks--;
        if (forwardSpeedHoldTicks <= 0) {
            resetForwardSpeedCap(client);
        }
    }

    private static void resetForwardSpeedCap(Minecraft client) {
        if (forwardSpeed7127Active) {
            forwardSpeed7127Active = false;
            forwardSpeedHoldTicks = 0;
            if (client != null && client.player != null) {
                sendCommand(client, "attribute " + botName + " minecraft:movement_speed base set " + String.format(Locale.ROOT, "%.2f", DEFAULT_MOVEMENT_SPEED_BASE));
            }
        }
    }

    private void tickStrafeAndTapBack(Minecraft client, Player bot) {
        if (strafeTicksRemaining > 0) {
            strafeTicksRemaining--;
            if (strafeForwardActive) {
                enableForwardSpeed7127(client, 2);
                sendCommand(client, "player " + botName + " move forward");
            }
            if (strafeSideDir != null) {
                sendCommand(client, "player " + botName + " " + strafeSideDir);
            }
            if (strafeTicksRemaining == 0) {
                strafeForwardActive = false;
                strafeSideDir = null;
                resetForwardSpeedCap(client);
                sendCommand(client, "player " + botName + " move");
            }
        }

        // Post-hit ground tap-back: stop move -> +1t move backward -> 2 ticks -> stop move
        if (postHitBackStep > 0) {
            switch (postHitBackStep) {
                case 1 -> postHitBackStep = 2;
                case 2 -> {
                    sendCommand(client, "player " + botName + " move backward");
                    postHitBackStep = 3;
                }
                case 3 -> {
                    sendCommand(client, "player " + botName + " move backward");
                    postHitBackStep = 4;
                }
                case 4 -> {
                    sendCommand(client, "player " + botName + " move");
                    postHitBackStep = 0;
                }
            }
        }
    }

    private void startPostHitStopAndTapBack(Minecraft client, Player bot) {
        strafeTicksRemaining = 0;
        strafeForwardActive = false;
        strafeSideDir = null;
        resetForwardSpeedCap(client);
        sendCommand(client, "player " + botName + " move");

        if (bot.onGround() && postHitBackStep == 0 && RANDOM.nextFloat() < 0.90F) {
            postHitBackStep = 1;
        }
    }

    private void handleSpinAroundOpponent(Minecraft client, Player bot, Player opponent) {
        if (spinTicksRemaining > 0) {
            if (opponent != null && opponent.isAlive() && (isOpponentRunningAway(opponent, bot) || isHoldingFood(opponent))) {
                stopSpinAround(client);
                return;
            }
            spinTicksRemaining--;
            if (!spinJumping) {
                spinJumping = true;
                sendCommand(client, "player " + botName + " jump continuous");
            }
            sendCommand(client, "player " + botName + " move left");
            if (spinTicksRemaining == 0) {
                stopSpinAround(client);
            }
            return;
        }

        if (spinCooldownTicks > 0) {
            return;
        }

        if (opponent != null && opponent.isAlive()
            && !isOpponentRunningAway(opponent, bot)
            && !isHoldingFood(opponent)
            && bot.distanceTo(opponent) <= 5.5
            && RANDOM.nextFloat() < 0.05F) {
            spinTicksRemaining = randomRange(60, 100);
            spinCooldownTicks = randomRange(130, 200);
            spinJumping = true;
            sendCommand(client, "player " + botName + " jump continuous");
            sendCommand(client, "player " + botName + " move left");
        }
    }

    private static void stopSpinAround(Minecraft client) {
        boolean hadSpin = spinTicksRemaining > 0 || spinJumping;
        spinTicksRemaining = 0;
        if (spinJumping) {
            spinJumping = false;
            if (client != null && client.player != null) {
                sendCommand(client, "player " + botName + " jump");
            }
        }
        if (hadSpin && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " move");
        }
    }

    private void handleSurroundBackwardStep(Minecraft client, Player bot) {
        Level level = client.level;
        if (level == null) return;

        if (surroundEscapeTicks > 0) {
            surroundEscapeTicks--;
            sendCommand(client, "player " + botName + " move backward");
            if (surroundEscapeSideDir != null) {
                sendCommand(client, "player " + botName + " " + surroundEscapeSideDir);
            }
            if (!isSurroundedByCobwebs(level, bot) || surroundEscapeTicks == 0) {
                stopSurroundEscape(client);
            }
            return;
        }

        if (surroundEscapeCooldown > 0 || spacingRetreatingWithGapple) {
            return;
        }

        if (isSurroundedByCobwebs(level, bot) && RANDOM.nextFloat() < 0.14F) {
            surroundEscapeTicks = randomRange(4, 8);
            surroundEscapeCooldown = randomRange(28, 50);
            surroundEscapeSideDir = chooseSideAwayFromCobwebs(level, bot);
            sendCommand(client, "player " + botName + " move backward");
            if (surroundEscapeSideDir != null) {
                sendCommand(client, "player " + botName + " " + surroundEscapeSideDir);
            }
        }
    }

    private static void stopSurroundEscape(Minecraft client) {
        boolean wasEscaping = surroundEscapeTicks > 0 || surroundEscapeSideDir != null;
        surroundEscapeTicks = 0;
        surroundEscapeSideDir = null;
        if (wasEscaping && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " move");
        }
    }

    private boolean isSurroundedByCobwebs(Level level, Player bot) {
        BlockPos base = bot.blockPosition();
        int webSides = 0;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos p = base.relative(dir);
            if (level.getBlockState(p).is(Blocks.COBWEB) || level.getBlockState(p.above()).is(Blocks.COBWEB)) {
                webSides++;
            }
        }
        return webSides >= 2;
    }

    private String chooseSideAwayFromCobwebs(Level level, Player bot) {
        Vec3 look = bot.getLookAngle().normalize();
        Vec3 flatLook = new Vec3(look.x, 0, look.z);
        if (flatLook.lengthSqr() < 0.001) flatLook = new Vec3(0, 0, 1);
        else flatLook = flatLook.normalize();
        Vec3 flatRight = new Vec3(-flatLook.z, 0, flatLook.x);

        BlockPos leftPos = BlockPos.containing(bot.getX() - flatRight.x * 1.2, bot.getY(), bot.getZ() - flatRight.z * 1.2);
        BlockPos rightPos = BlockPos.containing(bot.getX() + flatRight.x * 1.2, bot.getY(), bot.getZ() + flatRight.z * 1.2);

        boolean webOnLeft = level.getBlockState(leftPos).is(Blocks.COBWEB) || level.getBlockState(leftPos.above()).is(Blocks.COBWEB);
        boolean webOnRight = level.getBlockState(rightPos).is(Blocks.COBWEB) || level.getBlockState(rightPos.above()).is(Blocks.COBWEB);

        if (webOnLeft && !webOnRight) return "move right";
        if (webOnRight && !webOnLeft) return "move left";
        return RANDOM.nextBoolean() ? "move left" : "move right";
    }

    private void tryPlaceLowHpInsideCobweb(Minecraft client, Player bot, Player opponent) {
        Level level = client.level;
        if (level == null) return;
        BlockPos targetPos = opponent.blockPosition();
        if (level.getBlockState(targetPos.below()).isAir() || !level.getBlockState(targetPos.below()).isSolidRender()) {
            return;
        }
        if (!level.getBlockState(targetPos).isAir() || level.getBlockState(targetPos).is(Blocks.COBWEB)) {
            return;
        }

        int webSlot = consumeOneCobweb(bot);
        if (webSlot == -1) return;

        if (webSlot >= 1 && webSlot <= 9) {
            sendCommand(client, "player " + botName + " hotbar " + webSlot);
        }
        sendCommand(client, "setblock " + targetPos.getX() + " " + targetPos.getY() + " " + targetPos.getZ() + " minecraft:cobweb replace");
        sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + targetPos.getX() + " " + targetPos.getY() + " " + targetPos.getZ() + " 1.0 1.0");
        timedCobwebs.add(new TimedCobweb(targetPos, 24));
    }

    private void tryPlaceOpponentCobwebWithoutOverwrite(Minecraft client, Player bot, Player opponent) {
        Level level = client.level;
        if (level == null) return;

        BlockPos oppFoot = opponent.blockPosition();
        if (level.getBlockState(oppFoot).is(Blocks.COBWEB) || level.getBlockState(oppFoot.above()).is(Blocks.COBWEB)) {
            return;
        }

        List<BlockPos> candidates = new ArrayList<>();
        candidates.add(oppFoot);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            candidates.add(oppFoot.relative(dir));
        }

        for (BlockPos cand : candidates) {
            if (cand.equals(bot.blockPosition()) || cand.equals(bot.blockPosition().above())) continue;
            if (level.getBlockState(cand).is(Blocks.COBWEB)) continue;
            if (!level.getBlockState(cand).isAir()) continue;
            if (level.getBlockState(cand.below()).isAir() || !level.getBlockState(cand.below()).isSolidRender()) continue;

            int webSlot = consumeOneCobweb(bot);
            if (webSlot == -1) return;

            if (webSlot >= 1 && webSlot <= 9) {
                sendCommand(client, "player " + botName + " hotbar " + webSlot);
            }
            sendCommand(client, "setblock " + cand.getX() + " " + cand.getY() + " " + cand.getZ() + " minecraft:cobweb replace");
            sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + cand.getX() + " " + cand.getY() + " " + cand.getZ() + " 1.0 1.0");
            return;
        }
    }

    private void tickTimedCobwebs(Minecraft client) {
        if (timedCobwebs.isEmpty() || client.level == null) return;
        ListIterator<TimedCobweb> it = timedCobwebs.listIterator();
        while (it.hasNext()) {
            TimedCobweb tc = it.next();
            int nextTicks = tc.ticksRemaining() - 1;
            if (nextTicks <= 0) {
                BlockPos p = tc.pos();
                if (client.level.getBlockState(p).is(Blocks.COBWEB)) {
                    sendCommand(client, "setblock " + p.getX() + " " + p.getY() + " " + p.getZ() + " minecraft:air replace");
                }
                it.remove();
            } else {
                it.set(new TimedCobweb(tc.pos(), nextTicks));
            }
        }
    }

    private void handlePearlAggro(Minecraft client, Player bot, Player opponent, boolean botTouchingCobweb) {
        Level level = client.level;
        if (level == null) return;

        // When bot's pearl is in flight, jump once right before it touches the ground
        if (botPearlInFlight) {
            botPearlFlightTicks++;
            Entity botPearl = findNearestThrownPearl(level, bot.position(), 32.0);
            boolean nearGround = false;
            if (botPearl != null) {
                Vec3 vel = botPearl.getDeltaMovement();
                BlockPos below = BlockPos.containing(botPearl.getX() + vel.x, botPearl.getY() + vel.y - 0.35, botPearl.getZ() + vel.z);
                nearGround = vel.y < -0.10 && (!level.getBlockState(below).isAir() || botPearl.onGround());
            } else if (botPearlFlightTicks >= 8) {
                nearGround = true;
            }

            if (nearGround && !botPearlJumpedOnLanding) {
                botPearlJumpedOnLanding = true;
                sendCommand(client, "player " + botName + " jump once");
                botPearlInFlight = false;
                botPearlFlightTicks = 0;
            } else if (botPearlFlightTicks >= 35) {
                botPearlInFlight = false;
                botPearlFlightTicks = 0;
            }
        }

        if (pearlAggroCooldownTicks > 0 || opponent == null || !opponent.isAlive()) {
            return;
        }

        // Skip pearl chase when bot has Elytra + Mace + Fireworks and opponent pearls
        if (hasElytraMaceAndFireworks(bot)) {
            return;
        }

        Entity oppPearl = findNearestThrownPearl(level, opponent.position(), 24.0);
        boolean oppThrewPearl = oppPearl != null;
        boolean oppLowWithBotHigherHp = opponent.getHealth() <= 8.0F && bot.getHealth() > opponent.getHealth();

        if (!oppLowWithBotHigherHp && !oppThrewPearl) {
            return;
        }

        // 95% chase chance
        if (RANDOM.nextFloat() > 0.95F) {
            return;
        }

        int pearlSlot = findPearlHotbarSlot(bot);
        if (pearlSlot == -1) {
            return; // Requires pearl in hotbar/inventory
        }

        Vec3 aimTarget = predictPearlTrajectoryTarget(level, bot, opponent, oppPearl);
        float[] rot = computeLookYawPitch(bot.getEyePosition(1.0F), aimTarget);

        pearlAggroCooldownTicks = 50;
        consumeOnePearlFromInventory(bot);
        sendCommand(client, "player " + botName + " hotbar " + pearlSlot);
        sendCommand(client, "execute as " + botName + " at " + botName + " run rotate @s " + String.format(Locale.ROOT, "%.1f %.1f", rot[0], rot[1]));
        sendCommand(client, "player " + botName + " use once");

        botPearlInFlight = true;
        botPearlFlightTicks = 0;
        botPearlJumpedOnLanding = false;
    }

    private Entity findNearestThrownPearl(Level level, Vec3 nearPos, double radius) {
        List<Entity> pearls = level.getEntitiesOfClass(
            Entity.class,
            new AABB(nearPos.x - radius, nearPos.y - radius, nearPos.z - radius, nearPos.x + radius, nearPos.y + radius, nearPos.z + radius),
            entity -> entity.isAlive() && entity.getType() == EntityType.ENDER_PEARL
        );
        Entity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Entity p : pearls) {
            double dSq = p.position().distanceToSqr(nearPos);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private Vec3 predictPearlTrajectoryTarget(Level level, Player bot, Player opponent, Entity oppPearl) {
        if (oppPearl != null) {
            Vec3 pos = oppPearl.position();
            Vec3 vel = oppPearl.getDeltaMovement();
            for (int t = 0; t < 12; t++) {
                Vec3 nextPos = pos.add(vel);
                BlockPos bp = BlockPos.containing(nextPos);
                if (!level.getBlockState(bp).isAir()) {
                    return Vec3.atCenterOf(bp);
                }
                pos = nextPos;
                vel = new Vec3(vel.x * 0.99, vel.y * 0.99 - 0.03, vel.z * 0.99);
            }
            return pos;
        }
        return opponent.getEyePosition(1.0F);
    }

    private float[] computeLookYawPitch(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horiz = Math.hypot(dx, dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        double arcLift = Math.min(0.35, horiz * 0.025);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy + arcLift, Math.max(0.001, horiz)));
        return new float[]{yaw, pitch};
    }

    private boolean hasElytraMaceAndFireworks(Player bot) {
        boolean hasElytra = bot.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
        boolean hasMace = false;
        boolean hasFirework = false;
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack st = bot.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            if (st.is(Items.ELYTRA)) hasElytra = true;
            if (st.getItem() instanceof MaceItem || st.is(Items.MACE)) hasMace = true;
            if (st.is(Items.FIREWORK_ROCKET)) hasFirework = true;
        }
        return hasElytra && hasMace && hasFirework;
    }

    private int findPearlHotbarSlot(Player bot) {
        for (int i = 0; i < 9; i++) {
            ItemStack st = bot.getInventory().getItem(i);
            if (!st.isEmpty() && st.is(Items.ENDER_PEARL) && st.getCount() > 0) {
                return i + 1;
            }
        }
        return -1;
    }

    private void consumeOnePearlFromInventory(Player bot) {
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack st = bot.getInventory().getItem(i);
            if (!st.isEmpty() && st.is(Items.ENDER_PEARL) && st.getCount() > 0) {
                st.shrink(1);
                return;
            }
        }
    }

    private boolean isOpponentRunningAway(Player opponent, Player bot) {
        if (opponent == null || bot == null) return false;
        return !isGenerallyFacing(opponent, bot) && opponent.getDeltaMovement().horizontalDistanceSqr() > 0.012;
    }

    // Upgraded aggro: lateral + jump movement without forward speed burst
    private void handleUpgradedAggro(
        Minecraft client,
        Player bot,
        Player opponent,
        boolean oppTouchingCobweb
    ) {
        if (aggroActiveTicks > 0) {
            aggroActiveTicks--;
            if (!continuousJumpingForAggro) {
                continuousJumpingForAggro = true;
                sendCommand(client, "player " + botName + " jump continuous");
            }
            if (aggroSideMoveDir != null) {
                sendCommand(client, "player " + botName + " " + aggroSideMoveDir);
            }

            if (aggroActiveTicks == 0) {
                stopAggroMovement(client);
            }
            return;
        }

        if (aggroCooldownTicks > 0 || oppTouchingCobweb) {
            return;
        }

        if (opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 11.0 && RANDOM.nextFloat() < 0.65F) {
            aggroActiveTicks = randomRange(10, 18);
            aggroCooldownTicks = randomRange(4, 8);
            aggroSideMoveDir = RANDOM.nextBoolean() ? "move left" : "move right";
            continuousJumpingForAggro = true;
            sendCommand(client, "player " + botName + " jump continuous");
            sendCommand(client, "player " + botName + " " + aggroSideMoveDir);
        }
    }

    private static void stopAggroMovement(Minecraft client) {
        boolean hadState = aggroActiveTicks > 0 || continuousJumpingForAggro || aggroSideMoveDir != null;
        aggroActiveTicks = 0;
        aggroSideMoveDir = null;
        if (continuousJumpingForAggro) {
            continuousJumpingForAggro = false;
            if (client != null && client.player != null) {
                sendCommand(client, "player " + botName + " jump");
            }
        }
        if (hadState && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " move");
        }
    }

    private void tryAttackWithShieldDrop(Minecraft client, Player bot, boolean alreadyUnshielded) {
        boolean holdingWeapon = isWeaponItem(bot.getMainHandItem());
        if (holdingWeapon && !alreadyUnshielded && (botForcedShieldActive || isEntityShielding(bot))) {
            botForcedShieldActive = false;
            botShieldHoldTicks = 0;
            sendCommand(client, "player " + botName + " use once");
        }
        sendCommand(client, "player " + botName + " attack once");
    }

    private void tickFoodEatingSoundIllusion(Minecraft client, Player bot) {
        if (!isHoldingFood(bot)) {
            foodEatSoundTicks = 0;
            return;
        }

        foodEatSoundTicks++;
        if (foodEatSoundTicks <= 35) {
            if ((foodEatSoundTicks - 1) % 5 == 0) {
                sendCommand(client, "execute as " + botName + " at " + botName + " run playsound minecraft:entity.generic.eat master @a ~ ~ ~ 1 1");
            }
        } else if (foodEatSoundTicks == 36) {
            sendCommand(client, "execute as " + botName + " at " + botName + " run playsound minecraft:entity.player.burp master @a ~ ~ ~ 1 1");
            foodEatSoundTicks = 0;
        }
    }

    private void syncSpearAttackSpeedAttribute(Minecraft client, Player bot) {
        boolean holdingSpear = isSpearItem(bot.getMainHandItem()) || spearTechStep >= 2;
        if (holdingSpear && !spearAttackSpeedApplied) {
            spearAttackSpeedApplied = true;
            sendCommand(client, "attribute " + botName + " minecraft:attack_speed base set 10");
        } else if (!holdingSpear && spearAttackSpeedApplied) {
            clearSpearAttackSpeed(client);
        }
    }

    private static void clearSpearAttackSpeed(Minecraft client) {
        if (spearAttackSpeedApplied) {
            spearAttackSpeedApplied = false;
            if (client != null && client.player != null) {
                sendCommand(client, "attribute " + botName + " minecraft:attack_speed modifier remove pvpbot_spear_spd");
                sendCommand(client, "attribute " + botName + " minecraft:attack_speed base set 4");
            }
        }
    }

    private void handleHoldingGappleTechs(Minecraft client, Player bot) {
        int wcSlot = findHotbarSlot(bot, stack -> !stack.isEmpty() && stack.is(Items.WIND_CHARGE));
        boolean canWindCharge = windChargesEnabled
            && windChargeTechCooldownRemaining <= 0
            && wcSlot != -1
            && !hasRoofWithin7Blocks(client.level, bot);

        int spearHotbar = findLungeSpearHotbarSlot(bot);
        boolean canSpear = spearEnabled
            && spearTechCooldownRemaining <= 0
            && spearHotbar != -1;

        if (!canWindCharge && !canSpear) {
            return;
        }

        if (canWindCharge && canSpear) {
            if (RANDOM.nextBoolean()) {
                startWindChargeSequence(client, bot, wcSlot, true);
            } else {
                startSpearSequence(client, bot, spearHotbar);
            }
        } else if (canWindCharge) {
            startWindChargeSequence(client, bot, wcSlot, false);
        } else {
            startSpearSequence(client, bot, spearHotbar);
        }
    }

    private void startWindChargeSequence(Minecraft client, Player bot, int wcSlot, boolean allowSpearCombo) {
        windChargeTechCooldownRemaining = WINDCHARGE_TECH_COOLDOWN_TICKS;
        windChargeHotbarSlot = wcSlot;
        sendCommand(client, "execute as " + botName + " at " + botName + " run rotate @s ~ 90");
        windChargeTechStep = 2;

        if (allowSpearCombo && spearEnabled && spearTechCooldownRemaining <= 0 && RANDOM.nextFloat() < 0.45F) {
            pendingPostWindChargeSpearTicks = 7;
        } else {
            pendingPostWindChargeSpearTicks = -1;
        }
    }

    private void startSpearSequence(Minecraft client, Player bot, int spearHotbar) {
        spearTechCooldownRemaining = SPEAR_TECH_COOLDOWN_TICKS;
        int gapSlot = findBestFoodHotbarSlot(bot);
        spearReturnFoodSlot = gapSlot != -1 ? gapSlot : 1;
        spearActiveSlot = spearHotbar;
        spearHoldTicksElapsed = 0;

        sendCommand(client, "player " + botName + " jump once");
        spearTechStep = 2;
    }

    private void tickWindChargeAndSpearTechs(Minecraft client, Player bot, boolean botTouchingCobweb) {
        if (windChargeStrafeTicks > 0) {
            windChargeStrafeTicks--;
            if (windChargeStrafeTicks == 0) {
                sendCommand(client, "player " + botName + " move");
            }
        }

        if (windChargeHoldGappleTicks > 0) {
            windChargeHoldGappleTicks--;
            int gapSlot = findBestFoodHotbarSlot(bot);
            if (gapSlot != -1 && spearTechStep == 0) {
                sendCommand(client, "player " + botName + " hotbar " + gapSlot);
            }
        }

        if (windChargeTechStep == 2) {
            int slot = windChargeHotbarSlot != -1 ? windChargeHotbarSlot : findHotbarSlot(bot, stack -> !stack.isEmpty() && stack.is(Items.WIND_CHARGE));
            if (slot != -1) {
                windChargeHotbarSlot = slot;
                sendCommand(client, "player " + botName + " hotbar " + slot);
                windChargeTechStep = 3;
            } else {
                windChargeTechStep = 0;
                windChargeHotbarSlot = -1;
            }
        } else if (windChargeTechStep == 3) {
            if (!botTouchingCobweb) {
                sendCommand(client, "player " + botName + " jump once");
            }
            windChargeTechStep = 4;
        } else if (windChargeTechStep == 4) {
            sendCommand(client, "player " + botName + " use once");

            String[] dirs = {"move left", "move right", "move backward"};
            String chosenDir = dirs[RANDOM.nextInt(dirs.length)];
            windChargeStrafeTicks = 20;
            sendCommand(client, "player " + botName + " " + chosenDir);

            int gapSlot = findBestFoodHotbarSlot(bot);
            if (gapSlot != -1) {
                sendCommand(client, "player " + botName + " hotbar " + gapSlot);
            }
            windChargeHoldGappleTicks = 36;
            windChargeTechStep = 0;
            windChargeHotbarSlot = -1;
        }

        if (pendingPostWindChargeSpearTicks > 0) {
            pendingPostWindChargeSpearTicks--;
            if (pendingPostWindChargeSpearTicks == 0 && spearEnabled && spearTechCooldownRemaining <= 0) {
                int spearHotbar = findLungeSpearHotbarSlot(bot);
                if (spearHotbar != -1) {
                    startSpearSequence(client, bot, spearHotbar);
                }
            }
        }

        if (spearTechStep == 2) {
            int slot = spearActiveSlot != -1 ? spearActiveSlot : findLungeSpearHotbarSlot(bot);
            if (slot != -1) {
                spearActiveSlot = slot;
                spearHoldTicksElapsed = 1;
                spearTechStep = 3;
                sendCommand(client, "attribute " + botName + " minecraft:attack_speed base set 10");
                spearAttackSpeedApplied = true;
                sendCommand(client, "player " + botName + " hotbar " + slot);
            } else {
                spearTechStep = 0;
            }
        } else if (spearTechStep == 3) {
            int slot = spearActiveSlot != -1 ? spearActiveSlot : findLungeSpearHotbarSlot(bot);
            if (slot != -1) {
                sendCommand(client, "player " + botName + " hotbar " + slot);
            }

            if (spearHoldTicksElapsed == 1) {
                tryAttackWithShieldDrop(client, bot, false);
            }

            if (spearHoldTicksElapsed >= 5) {
                int foodSlot = spearReturnFoodSlot != -1 ? spearReturnFoodSlot : findBestFoodHotbarSlot(bot);
                if (foodSlot != -1) {
                    sendCommand(client, "player " + botName + " hotbar " + foodSlot);
                }
                spearTechStep = 0;
                spearHoldTicksElapsed = 0;
                spearActiveSlot = -1;
                spearReturnFoodSlot = -1;
                clearSpearAttackSpeed(client);
            } else {
                spearHoldTicksElapsed++;
            }
        }
    }

    private boolean hasRoofWithin7Blocks(Level level, Player bot) {
        if (level == null || bot == null) return true;
        BlockPos start = bot.blockPosition().above();
        for (int dy = 0; dy <= 7; dy++) {
            BlockPos check = start.above(dy);
            BlockState state = level.getBlockState(check);
            if (!state.isAir() && !state.is(Blocks.COBWEB)) {
                return true;
            }
        }
        return false;
    }

    private int findLungeSpearHotbarSlot(Player bot) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (isSpearWithLunge(stack)) {
                return i + 1;
            }
        }
        return -1;
    }

    private boolean isSpearItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Identifier itemKey = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return itemKey.getPath().contains("spear");
    }

    private boolean isSpearWithLunge(ItemStack stack) {
        if (!isSpearItem(stack)) {
            return false;
        }
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            String enchId = holder.getRegisteredName();
            if (enchId != null && enchId.contains("lunge") && enchantments.getLevel(holder) > 0) {
                return true;
            }
        }
        return false;
    }

    private int findBestFoodHotbarSlot(Player bot) {
        int egapple = findHotbarSlot(bot, stack -> !stack.isEmpty() && stack.is(Items.ENCHANTED_GOLDEN_APPLE));
        if (egapple != -1) return egapple;
        int gapple = findHotbarSlot(bot, stack -> !stack.isEmpty() && stack.is(Items.GOLDEN_APPLE));
        if (gapple != -1) return gapple;
        return findHotbarSlot(bot, stack -> !stack.isEmpty() && stack.has(DataComponents.FOOD));
    }

    private void handleWebBubbleLogic(Minecraft client, Player bot, Player opponent, boolean botTookDamage) {
        Level level = client.level;
        if (level == null) return;

        if (webBubblePhase > 0) {
            switch (webBubblePhase) {
                case 1 -> {
                    webBubblePhaseTicks--;
                    if (webBubbleTargetBlock == null) {
                        webBubblePhase = 0;
                        return;
                    }
                    double targetX = webBubbleTargetBlock.getX() + 0.5;
                    double targetZ = webBubbleTargetBlock.getZ() + 0.5;
                    double dx = targetX - bot.getX();
                    double dz = targetZ - bot.getZ();
                    double horizDist = Math.hypot(dx, dz);

                    if (horizDist <= 0.16) {
                        sendCommand(client, "player " + botName + " move");
                        sendCommand(client, "player " + botName + " stop");
                        webBubblePhase = 2;
                        webBubblePhaseTicks = 2;
                        return;
                    }

                    if (webBubblePhaseTicks <= 0) {
                        sendCommand(client, "player " + botName + " move");
                        webBubblePhase = 0;
                        webBubbleTargetBlock = null;
                        return;
                    }

                    float yawRad = (float) Math.toRadians(bot.getYRot());
                    double forwardX = -Math.sin(yawRad);
                    double forwardZ = Math.cos(yawRad);
                    double rightX = Math.cos(yawRad);
                    double rightZ = Math.sin(yawRad);

                    double forwardDot = dx * forwardX + dz * forwardZ;
                    double rightDot = dx * rightX + dz * rightZ;

                    if (Math.abs(forwardDot) >= Math.abs(rightDot)) {
                        sendCommand(client, forwardDot > 0 ? "player " + botName + " move forward" : "player " + botName + " move backward");
                    } else {
                        sendCommand(client, rightDot > 0 ? "player " + botName + " move right" : "player " + botName + " move left");
                    }
                }
                case 2 -> {
                    sendCommand(client, "player " + botName + " stop");
                    webBubblePhaseTicks--;
                    if (webBubblePhaseTicks <= 0) {
                        int webSlot = consumeOneCobweb(bot);
                        if (webSlot == -1) {
                            webBubblePhase = 0;
                            webBubbleTargetBlock = null;
                            return;
                        }
                        int targetHotbar = (webSlot >= 1 && webSlot <= 9) ? webSlot : 1;
                        BlockPos footPos = bot.blockPosition();
                        sendCommand(client, "player " + botName + " hotbar " + targetHotbar);
                        sendCommand(client, "execute as " + botName + " at " + botName + " run rotate @s ~ 90");
                        if (level.getBlockState(footPos).isAir() || level.getBlockState(footPos).is(Blocks.COBWEB)) {
                            sendCommand(client, "setblock " + footPos.getX() + " " + footPos.getY() + " " + footPos.getZ() + " minecraft:cobweb replace");
                            sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + footPos.getX() + " " + footPos.getY() + " " + footPos.getZ() + " 1.0 1.0");
                        }
                        webBubblePhase = 3;
                        webBubblePhaseTicks = randomRange(2, 4);
                    }
                }
                case 3 -> {
                    sendCommand(client, "player " + botName + " stop");
                    webBubblePhaseTicks--;
                    if (webBubblePhaseTicks <= 0) {
                        int webSlot = consumeOneCobweb(bot);
                        if (webSlot != -1) {
                            int targetHotbar = (webSlot >= 1 && webSlot <= 9) ? webSlot : 1;
                            BlockPos headPos = bot.blockPosition().above();
                            sendCommand(client, "player " + botName + " hotbar " + targetHotbar);
                            if (level.getBlockState(headPos).isAir() || level.getBlockState(headPos).is(Blocks.COBWEB)) {
                                sendCommand(client, "setblock " + headPos.getX() + " " + headPos.getY() + " " + headPos.getZ() + " minecraft:cobweb replace");
                                sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + headPos.getX() + " " + headPos.getY() + " " + headPos.getZ() + " 1.0 1.0");
                            }
                        }
                        int foodSlot = findBestFoodHotbarSlot(bot);
                        if (foodSlot != -1) {
                            sendCommand(client, "player " + botName + " hotbar " + foodSlot);
                        }
                        webBubblePhase = 4;
                        webBubblePhaseTicks = 36;
                    }
                }
                case 4 -> {
                    sendCommand(client, "player " + botName + " stop");
                    int foodSlot = findBestFoodHotbarSlot(bot);
                    if (foodSlot != -1) {
                        sendCommand(client, "player " + botName + " hotbar " + foodSlot);
                    }

                    webBubblePhaseTicks--;
                    if (webBubblePhaseTicks <= 0) {
                        webBubblePhase = 0;
                        webBubbleTargetBlock = null;
                    }
                }
            }
            return;
        }

        if (!webBubbleEnabled || webBubbleCooldownRemaining > 0) {
            return;
        }
        if (getEffectiveCobwebCount(bot) <= 0) {
            return;
        }
        if (bot.getHealth() > 6.0F) {
            return;
        }

        float triggerChance = 0.35F;
        if (opponent != null && opponent.isAlive() && isOpponentMissingHelmetWithOtherArmor(opponent)) {
            triggerChance = 0.60F;
        }

        if (botTookDamage || RANDOM.nextInt(15) == 0) {
            webBubbleCooldownRemaining = WEBBUBBLE_COOLDOWN_TICKS;
            if (RANDOM.nextFloat() < triggerChance) {
                BlockPos bestSpot = findBestWebBubbleSpot(level, bot);
                if (bestSpot != null) {
                    webBubbleTargetBlock = bestSpot;
                    webBubblePhase = 1;
                    webBubblePhaseTicks = 20;
                }
            }
        }
    }

    private boolean isOpponentMissingHelmetWithOtherArmor(Player opponent) {
        if (opponent == null) return false;
        boolean noHelmet = opponent.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        boolean hasOtherArmor = !opponent.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
            || !opponent.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
            || !opponent.getItemBySlot(EquipmentSlot.FEET).isEmpty();
        return noHelmet && hasOtherArmor;
    }

    private BlockPos findBestWebBubbleSpot(Level level, Player bot) {
        BlockPos origin = bot.blockPosition();
        BlockPos best = null;
        int bestScore = Integer.MIN_VALUE;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos candidate = origin.offset(dx, 0, dz);
                if (!level.getBlockState(candidate).isAir() && !level.getBlockState(candidate).is(Blocks.COBWEB)) {
                    continue;
                }
                if (!level.getBlockState(candidate.above()).isAir() && !level.getBlockState(candidate.above()).is(Blocks.COBWEB)) {
                    continue;
                }
                if (level.getBlockState(candidate.below()).isAir()) {
                    continue;
                }

                int wallScore = 0;
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    if (!level.getBlockState(candidate.relative(dir)).isAir()) wallScore += 2;
                    if (!level.getBlockState(candidate.above().relative(dir)).isAir()) wallScore += 2;
                }
                if (dx == 0 && dz == 0) wallScore += 3;

                if (wallScore > bestScore) {
                    bestScore = wallScore;
                    best = candidate;
                }
            }
        }
        return best;
    }

    private boolean canAttackSafely() {
        return postCobwebAttackSuppressTicks <= 0;
    }

    private boolean isOpponentHeadWebbed(Level level, Player opponent) {
        if (level == null || opponent == null) return false;
        BlockPos headPos = opponent.blockPosition().above();
        return level.getBlockState(headPos).is(Blocks.COBWEB)
            || level.getBlockState(BlockPos.containing(opponent.getX(), opponent.getEyeY(), opponent.getZ())).is(Blocks.COBWEB);
    }

    private void tryHeadwebPressurePlateTrap(Minecraft client, Player bot, Player opponent) {
        Level level = client.level;
        if (level == null || opponent == null || !opponent.isAlive()) return;
        if (pressurePlateTrapCooldown > 0) return;
        if (bot.distanceTo(opponent) > 4.0) return;

        int plateInvSlot = findPressurePlateInventorySlot(bot);
        if (plateInvSlot == -1) return;

        BlockPos oppFeet = opponent.blockPosition();
        BlockPos targetFloorPos = null;

        if (!level.getBlockState(oppFeet.below()).isAir() && level.getBlockState(oppFeet.below()).isSolidRender()) {
            targetFloorPos = oppFeet;
        } else if (level.getBlockState(oppFeet).isAir() && !level.getBlockState(oppFeet.below(2)).isAir()) {
            targetFloorPos = oppFeet.below();
        } else if (!level.getBlockState(oppFeet.below()).isAir()) {
            targetFloorPos = oppFeet;
        }

        if (targetFloorPos == null) {
            return;
        }

        BlockState existingState = level.getBlockState(targetFloorPos);
        if (existingState.is(Blocks.COBWEB) || existingState.getBlock().getDescriptionId().contains("pressure_plate")) {
            return;
        }
        if (level.getBlockState(targetFloorPos.below()).isAir()) {
            return;
        }

        ItemStack plateStack = bot.getInventory().getItem(plateInvSlot);
        String plateId = getBlockId(plateStack);

        pressurePlateTrapCooldown = 80;
        plateStack.shrink(1);

        if (plateInvSlot >= 0 && plateInvSlot < 9) {
            sendCommand(client, "player " + botName + " hotbar " + (plateInvSlot + 1));
        }

        if (!existingState.isAir()) {
            sendCommand(client, "playsound minecraft:block.stone.break block @a " + targetFloorPos.getX() + " " + targetFloorPos.getY() + " " + targetFloorPos.getZ() + " 1.0 1.0");
            sendCommand(client, "setblock " + targetFloorPos.getX() + " " + targetFloorPos.getY() + " " + targetFloorPos.getZ() + " minecraft:air replace");
        }
        sendCommand(client, "setblock " + targetFloorPos.getX() + " " + targetFloorPos.getY() + " " + targetFloorPos.getZ() + " " + plateId + " replace");
        sendCommand(client, "playsound minecraft:block.wood.place block @a " + targetFloorPos.getX() + " " + targetFloorPos.getY() + " " + targetFloorPos.getZ() + " 1.0 1.0");
        equipPreferredShieldWeapon(client, bot);
    }

    private int findPressurePlateInventorySlot(Player bot) {
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getCount() > 0) {
                Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
                if (key.getPath().endsWith("_pressure_plate")) {
                    return i;
                }
            }
        }
        return -1;
    }

    private boolean hasWallOrCeilingSupport(Level level, BlockPos pos) {
        if (level == null || pos == null) return false;
        if (!level.getBlockState(pos.above()).isAir()) {
            return true;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!level.getBlockState(pos.relative(dir)).isAir()) {
                return true;
            }
        }
        return false;
    }

    private boolean isOpponentCollidingWallOrCorner(Level level, Player opponent) {
        if (level == null || opponent == null) return false;
        if (opponent.horizontalCollision) {
            return true;
        }
        BlockPos feet = opponent.blockPosition();
        BlockPos head = feet.above();
        int solidSides = 0;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!level.getBlockState(feet.relative(dir)).isAir() || !level.getBlockState(head.relative(dir)).isAir()) {
                solidSides++;
            }
        }
        return solidSides >= 1;
    }

    private void tryHeadWebbing(Minecraft client, Player bot, Player opponent) {
        Level level = client.level;
        if (level == null || opponent == null || !opponent.isAlive()) return;
        if (bot.distanceTo(opponent) > 4.0 || isHoldingFood(bot)) return;
        if (!isOpponentCollidingWallOrCorner(level, opponent)) return;

        BlockPos headPos = opponent.blockPosition().above();
        if (!level.getBlockState(headPos).isAir()) return;
        if (!hasWallOrCeilingSupport(level, headPos)) return;
        if (!isSafeCobwebPos(bot, headPos)) return;

        int webSlot = consumeOneCobweb(bot);
        if (webSlot == -1) return;

        headWebbingCooldownRemaining = HEADWEBBING_COOLDOWN_TICKS;
        cobwebCooldownTicks = Math.max(cobwebCooldownTicks, 30);
        postCobwebAttackSuppressTicks = 8;

        sendCommand(client, "execute as " + botName + " at " + botName + " run rotate @s ~ 25");
        if (webSlot >= 1 && webSlot <= 9) {
            sendCommand(client, "player " + botName + " hotbar " + webSlot);
        }
        sendCommand(client, "setblock " + headPos.getX() + " " + headPos.getY() + " " + headPos.getZ() + " minecraft:cobweb replace");
        sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + headPos.getX() + " " + headPos.getY() + " " + headPos.getZ() + " 1.0 1.0");
    }

    private boolean isInCobwebRange(Player bot, Player opponent) {
        if (bot == null || opponent == null || !opponent.isAlive()) {
            return false;
        }
        double dist = bot.distanceTo(opponent);
        return dist >= 2.5 && dist <= 4.0;
    }

    private boolean isSafeCobwebPos(Player bot, BlockPos pos) {
        if (bot == null || pos == null) return false;
        BlockPos botPos = bot.blockPosition();
        if (Math.abs(pos.getX() - botPos.getX()) <= 1 && Math.abs(pos.getZ() - botPos.getZ()) <= 1) {
            return false;
        }
        if (bot.distanceToSqr(Vec3.atCenterOf(pos)) < 4.84) {
            return false;
        }
        return true;
    }

    private void handleHitSelectLogic(Minecraft client, Player bot, Player opponent, boolean botTookDamage, boolean botWebbed) {
        if (!hitSelectEnabled || botWebbed || postCobwebAttackSuppressTicks > 0) {
            hitSelectHoldingAttack = false;
            hitSelectWindowRemaining = 0;
            return;
        }

        if (opponent != null && opponent.isAlive()) {
            double dist = bot.distanceTo(opponent);
            UUID oppId = opponent.getUUID();
            boolean isFirstEncounter = !hitSelectSeenOpponents.contains(oppId) && dist >= 5.0 && dist <= 10.0;

            if (isFirstEncounter && hitSelectCooldownRemaining <= 0 && hitSelectWindowRemaining <= 0 && !hitSelectHoldingAttack) {
                hitSelectSeenOpponents.add(oppId);
                if (RANDOM.nextFloat() < 0.60F) {
                    hitSelectCooldownRemaining = HITSELECT_COOLDOWN_TICKS;
                    hitSelectWindowRemaining = HITSELECT_WINDOW_TICKS;
                    hitSelectHoldingAttack = true;
                    sendCommand(client, "player " + botName + " attack");
                }
            }
        }

        if (hitSelectHoldingAttack) {
            if (botTookDamage) {
                hitSelectHoldingAttack = false;
                hitSelectWindowRemaining = 0;
                tryAttackWithShieldDrop(client, bot, false);
                return;
            }

            if (hitSelectWindowRemaining > 0) {
                hitSelectWindowRemaining--;
                if (hitSelectWindowRemaining == 0) {
                    hitSelectHoldingAttack = false;
                }
            }
        }
    }

    private void maintainCobwebDistance(Minecraft client, Player bot, Player opponent) {
        if (opponent == null || !opponent.isAlive()) return;
        double dist = bot.distanceTo(opponent);
        if (dist < 2.5) {
            sendCommand(client, "player " + botName + " move backward");
        } else if (dist > 3.2) {
            sendCommand(client, "player " + botName + " move left");
        }
    }

    private void handleIdleOpponentJump(Minecraft client, Player bot, Player opponent) {
        if (opponent == null || !opponent.isAlive()) {
            return;
        }

        double dist = bot.distanceTo(opponent);
        boolean opponentEngaging = opponent.swinging
            || opponent.hurtTime > 0
            || bot.hurtTime > 0
            || aggressiveOpponents.contains(opponent.getUUID())
            || dist < 5.0;

        if (dist <= 12.0 && !opponentEngaging && idleJumpCooldownTicks <= 0 && bot.onGround()) {
            idleJumpCooldownTicks = randomRange(18, 30);
            sendCommand(client, "player " + botName + " jump once");
        }
    }

    private void handleAnklesAndJukes(Minecraft client, Player bot, Player opponent, boolean botTookDamage) {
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
        if (((dist >= 3.0 && dist <= 4.0) || (dist > 4.0 && dist <= 6.5 && RANDOM.nextInt(2) == 0)) && RANDOM.nextInt(2) == 0) {
            String[] dirs = {"move left", "move right", "move backward"};
            anklesMoveDir = dirs[RANDOM.nextInt(dirs.length)];
            anklesTicksRemaining = randomRange(2, 5);
            anklesCooldownTicks = randomRange(6, 12);
            sendCommand(client, "player " + botName + " " + anklesMoveDir);
            if (RANDOM.nextInt(3) == 0) {
                sendCommand(client, "player " + botName + " jump once");
            }
        }
    }

    private void handleRandomWasdMovement(Minecraft client, Player bot) {
        if (randomWasdTicksRemaining > 0) {
            randomWasdTicksRemaining--;
            if (randomWasdTicksRemaining == 0) {
                sendCommand(client, "player " + botName + " move");
            }
            return;
        }

        if (randomWasdCooldownTicks > 0) {
            randomWasdCooldownTicks--;
            return;
        }

        if (strafeTicksRemaining > 0 || aggroActiveTicks > 0) {
            return;
        }

        if (RANDOM.nextInt(3) == 0) {
            String[] dirs = {"move left", "move right", "move backward"};
            String chosen = dirs[RANDOM.nextInt(dirs.length)];
            randomWasdTicksRemaining = randomRange(2, 5);
            randomWasdCooldownTicks = randomRange(12, 26);
            sendCommand(client, "player " + botName + " " + chosen);
        }
    }

    private void trackAggressivePlayers(Minecraft client, Player bot) {
        if (client.level == null) return;
        for (Player p : client.level.getEntitiesOfClass(
            Player.class,
            bot.getBoundingBox().inflate(14.0),
            candidate -> candidate != bot && !isBotEntity(candidate) && !candidate.getUUID().equals(client.player.getUUID())
        )) {
            if (p.swinging || (p.hurtTime > 0 && bot.hurtTime > 0)) {
                aggressiveOpponents.add(p.getUUID());
            }
        }
    }

    // Counter-web / windcharge when bot touches cobweb without water-bucket head-water escape
    private void tickCobwebCounterWithoutWater(Minecraft client, Player bot, Player opponent, boolean botTouchingCobweb) {
        if (botTouchingCobweb && webBubblePhase == 0) {
            if (webCounterCooldownRemaining <= 0 && pendingCounterCobTicks < 0 && pendingWindChargeStep == 0
                && opponent != null && opponent.isAlive() && isInCobwebRange(bot, opponent)) {
                int wcSlot = findHotbarSlot(bot, stack -> !stack.isEmpty() && stack.is(Items.WIND_CHARGE));
                boolean hasWindCharge = wcSlot != -1;
                boolean canCob = cobwebEnabled && getEffectiveCobwebCount(bot) > 0 && canUseCobwebByConservation(bot, CobwebType.HITWEB);

                if (canCob && (!hasWindCharge || RANDOM.nextBoolean())) {
                    webCounterCooldownRemaining = WEB_COUNTER_COOLDOWN_TICKS;
                    pendingCounterCobTicks = randomRange(10, 20);
                } else if (hasWindCharge) {
                    webCounterCooldownRemaining = WEB_COUNTER_COOLDOWN_TICKS;
                    pendingWindChargeSlot = wcSlot;
                    sendCommand(client, "execute as " + botName + " at " + botName + " run rotate @s ~ 90");
                    pendingWindChargeStep = 2;
                }
            }
        }
    }

    private void tickPendingCounterCob(Minecraft client, Player bot, Player opponent) {
        if (pendingCounterCobTicks > 0) {
            pendingCounterCobTicks--;
            if (pendingCounterCobTicks == 0) {
                if (cobwebEnabled && getEffectiveCobwebCount(bot) > 0
                    && opponent != null && opponent.isAlive() && isInCobwebRange(bot, opponent)) {
                    BlockPos behindOpp = getBehindOpponentPos(opponent, RANDOM.nextBoolean());
                    executeCob(client, bot, opponent, behindOpp, CobwebType.HITWEB);
                }
            }
        }
    }

    private void tickPendingWindCharge(Minecraft client, Player bot, boolean botTouchingCobweb) {
        if (pendingWindChargeStep == 2) {
            int slot = pendingWindChargeSlot != -1 ? pendingWindChargeSlot : findHotbarSlot(bot, stack -> !stack.isEmpty() && stack.is(Items.WIND_CHARGE));
            if (slot != -1) {
                sendCommand(client, "player " + botName + " hotbar " + slot);
                pendingWindChargeStep = 3;
            } else {
                pendingWindChargeStep = 0;
                pendingWindChargeSlot = -1;
            }
        } else if (pendingWindChargeStep == 3) {
            if (!botTouchingCobweb) {
                sendCommand(client, "player " + botName + " jump once");
            }
            pendingWindChargeStep = 4;
        } else if (pendingWindChargeStep == 4) {
            sendCommand(client, "player " + botName + " use once");
            pendingWindChargeStep = 0;
            pendingWindChargeSlot = -1;
        }
    }

    private void handleBlocksLogic(Minecraft client, Player bot, Player opponent, boolean botTookDamage) {
        Level level = client.level;
        if (level == null) return;

        if (pendingStackedTopTicks > 0) {
            pendingStackedTopTicks--;
            if (pendingStackedTopTicks == 0 && pendingStackedTopPos != null && pendingStackedBlockId != null) {
                BlockPos topPos = pendingStackedTopPos;
                String blockId = pendingStackedBlockId;
                if (level.getBlockState(topPos).isAir() && !level.getBlockState(topPos.below()).isAir()) {
                    sendCommand(client, "setblock " + topPos.getX() + " " + topPos.getY() + " " + topPos.getZ() + " " + blockId + " replace");
                    playBlockSound(client, topPos, blockId);
                }
                pendingStackedTopPos = null;
                pendingStackedBlockId = null;
            }
        }

        if (blockActionCooldown > 0) {
            return;
        }

        if (opponent != null && opponent.isAlive()) {
            double dist = bot.distanceTo(opponent);
            Vec3 toOpp = opponent.position().subtract(bot.position());
            Vec3 flatToOpp = new Vec3(toOpp.x, 0, toOpp.z);
            if (flatToOpp.lengthSqr() < 0.001) flatToOpp = new Vec3(0, 0, 1);
            else flatToOpp = flatToOpp.normalize();
            Vec3 flatSide = new Vec3(-flatToOpp.z, 0, flatToOpp.x);

            boolean incomingThreat = botTookDamage
                || (opponent.swinging && dist <= 4.3)
                || (bot.getHealth() <= 10.0F && dist <= 4.5);

            if (incomingThreat && dist >= 2.2 && dist <= 4.8 && stackedBlockCooldownRemaining <= 0) {
                BlockPos shieldWallGround = BlockPos.containing(
                    bot.getX() + flatToOpp.x * 1.15,
                    bot.getY(),
                    bot.getZ() + flatToOpp.z * 1.15
                );
                if (!shieldWallGround.equals(bot.blockPosition())
                    && level.getBlockState(shieldWallGround).isAir()
                    && !level.getBlockState(shieldWallGround.below()).isAir()) {
                    String blockId = consumeBlockOrIllusion(client, bot);
                    if (blockId != null) {
                        stackedBlockCooldownRemaining = STACKED_BLOCK_COOLDOWN_TICKS;
                        blockActionCooldown = 14;
                        sendCommand(client, "setblock " + shieldWallGround.getX() + " " + shieldWallGround.getY() + " " + shieldWallGround.getZ() + " " + blockId + " replace");
                        playBlockSound(client, shieldWallGround, blockId);
                        sendCommand(client, RANDOM.nextBoolean() ? "player " + botName + " move left" : "player " + botName + " move right");
                        pendingStackedTopPos = shieldWallGround.above();
                        pendingStackedBlockId = blockId;
                        pendingStackedTopTicks = 2;
                        return;
                    }
                }
            }

            if (botTookDamage || (dist >= 2.6 && dist <= 5.0 && RANDOM.nextInt(14) == 0)) {
                int sideSign = RANDOM.nextBoolean() ? 1 : -1;
                BlockPos sideCover = BlockPos.containing(
                    bot.getX() + flatToOpp.x * 1.0 + flatSide.x * sideSign,
                    bot.getY(),
                    bot.getZ() + flatToOpp.z * 1.0 + flatSide.z * sideSign
                );
                if (!sideCover.equals(bot.blockPosition())
                    && level.getBlockState(sideCover).isAir()
                    && !level.getBlockState(sideCover.below()).isAir()) {
                    String blockId = consumeBlockOrIllusion(client, bot);
                    if (blockId != null) {
                        blockActionCooldown = 16;
                        sendCommand(client, "setblock " + sideCover.getX() + " " + sideCover.getY() + " " + sideCover.getZ() + " " + blockId + " replace");
                        playBlockSound(client, sideCover, blockId);
                        sendCommand(client, sideSign > 0 ? "player " + botName + " move right" : "player " + botName + " move left");
                        return;
                    }
                }
            }

            if (dist <= 8.0 && opponent.getY() > bot.getY() + 0.75) {
                BlockPos belowBot = bot.blockPosition().below();
                if (level.getBlockState(belowBot).isAir()) {
                    String blockId = consumeBlockOrIllusion(client, bot);
                    if (blockId != null) {
                        blockActionCooldown = 10;
                        sendCommand(client, "player " + botName + " jump once");
                        sendCommand(client, "setblock " + belowBot.getX() + " " + belowBot.getY() + " " + belowBot.getZ() + " " + blockId + " replace");
                        playBlockSound(client, belowBot, blockId);
                    }
                }
            }
        }
    }

    private void placeBoostBlockUnderBot(Minecraft client, Player bot) {
        Level level = client.level;
        if (level == null) return;

        BlockPos targetPos = bot.blockPosition().below();
        if (!level.getBlockState(targetPos).isAir()) {
            return;
        }

        String blockId = consumeBlockOrIllusion(client, bot);
        if (blockId == null) return;

        blockActionCooldown = 10;
        sendCommand(client, "setblock " + targetPos.getX() + " " + targetPos.getY() + " " + targetPos.getZ() + " " + blockId + " replace");
        playBlockSound(client, targetPos, blockId);
    }

    private String consumeBlockOrIllusion(Minecraft client, Player bot) {
        int blockSlot = findPlaceableBlockSlot(bot);
        if (blockSlot != -1) {
            ItemStack bStack = bot.getInventory().getItem(blockSlot - 1);
            String blockId = getBlockId(bStack);
            consumeOneItemInSlot(bot, blockSlot);
            sendCommand(client, "player " + botName + " hotbar " + blockSlot);
            return blockId;
        }
        if (fallbackBlockCount > 0) {
            fallbackBlockCount--;
            return "minecraft:cobblestone";
        }
        return null;
    }

    private void playBlockSound(Minecraft client, BlockPos pos, String blockId) {
        String soundName = "minecraft:block.stone.place";
        if (blockId.contains("wood") || blockId.contains("plank") || blockId.contains("log")) {
            soundName = "minecraft:block.wood.place";
        } else if (blockId.contains("dirt") || blockId.contains("grass")) {
            soundName = "minecraft:block.grass.place";
        } else if (blockId.contains("wool")) {
            soundName = "minecraft:block.wool.place";
        }
        sendCommand(client, "playsound " + soundName + " block @a " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " 1.0 1.0");
    }

    private int findPlaceableBlockSlot(Player bot) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem && !stack.is(Items.COBWEB)) {
                Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
                if (!key.getPath().endsWith("_pressure_plate")) {
                    return i + 1;
                }
            }
        }
        return -1;
    }

    private String getBlockId(ItemStack stack) {
        if (stack.getItem() instanceof BlockItem blockItem) {
            return BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).toString();
        }
        return "minecraft:cobblestone";
    }

    private void consumeOneItemInSlot(Player bot, int hotbarSlot1To9) {
        ItemStack stack = bot.getInventory().getItem(hotbarSlot1To9 - 1);
        if (!stack.isEmpty() && stack.getCount() > 0) {
            stack.shrink(1);
        }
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
            if (!stillWebbedOnSide && (dodgeMoveTicksRemaining == 0 || (!webLeft && !webRight))) {
                dodgeMoveTicksRemaining = 0;
                dodgeMovingLeft = false;
                dodgeMovingRight = false;
                sendCommand(client, "player " + botName + " move");
            }
        }

        if (webLeft && !dodgeMovingRight && dodgeCooldownTicks <= 0) {
            dodgeCooldownTicks = 6;
            dodgeMovingRight = true;
            dodgeMovingLeft = false;
            dodgeMoveTicksRemaining = randomRange(2, 5);
            sendCommand(client, "player " + botName + " jump once");
            sendCommand(client, "player " + botName + " move right");
        }

        if (webRight && !dodgeMovingLeft && dodgeCooldownTicks <= 0) {
            dodgeCooldownTicks = 6;
            dodgeMovingLeft = true;
            dodgeMovingRight = false;
            dodgeMoveTicksRemaining = randomRange(2, 5);
            sendCommand(client, "player " + botName + " jump once");
            sendCommand(client, "player " + botName + " move left");
        }

        if (webFront && dodgeCooldownTicks <= 0) {
            dodgeCooldownTicks = 8;
            sendCommand(client, "player " + botName + " jump once");
        }

        if (webBehind && botTookDamage) {
            sendCommand(client, "player " + botName + " jump once");
        }
    }

    private boolean isEntityTouchingAnyCobweb(Level level, Player entity) {
        if (level == null || entity == null) return false;
        AABB box = entity.getBoundingBox().inflate(0.15);
        int minX = (int) Math.floor(box.minX);
        int maxX = (int) Math.floor(box.maxX);
        int minY = (int) Math.floor(box.minY);
        int maxY = (int) Math.floor(box.maxY);
        int minZ = (int) Math.floor(box.minZ);
        int maxZ = (int) Math.floor(box.maxZ);

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (level.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBWEB)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void handleBotShieldingLogic(Minecraft client, Player bot, Player opponent, boolean botTookDamage) {
        if (isHoldingFood(bot)) {
            if (botForcedShieldActive) {
                stopBotForcedShield(client);
            }
            return;
        }

        boolean hasOffhandShield = bot.getOffhandItem().is(Items.SHIELD) || bot.getOffhandItem().getItem() instanceof ShieldItem;
        if (!hasOffhandShield) {
            if (botForcedShieldActive) {
                stopBotForcedShield(client);
            }
            return;
        }

        if (opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 3.0 && isHoldingAxe(opponent)) {
            if (botForcedShieldActive) {
                botForcedShieldActive = false;
                botShieldHoldTicks = 0;
            }
            sendCommand(client, "player " + botName + " stop");
            return;
        }

        boolean oppHoldingWeapon = opponent != null && opponent.isAlive() && isWeaponItem(opponent.getMainHandItem());
        boolean oppRunningAway = isOpponentRunningAway(opponent, bot);

        if (!oppHoldingWeapon || oppRunningAway) {
            if (botForcedShieldActive) {
                stopBotForcedShield(client);
            }
            return;
        }

        if (botForcedShieldActive) {
            botShieldHoldTicks--;
            sendCommand(client, "player " + botName + " use continuous");

            if (botTookDamage) {
                sendCommand(client, "player " + botName + " use once");
                sendCommand(client, "player " + botName + " use continuous");
            }

            if ((clientTicks - lastShieldJumpTick) >= 12 && RANDOM.nextFloat() < 0.40F) {
                lastShieldJumpTick = clientTicks;
                sendCommand(client, "player " + botName + " jump once");
            }

            if (botShieldHoldTicks <= 0) {
                stopBotForcedShield(client);
            }
            return;
        }

        double dist = bot.distanceTo(opponent);
        if (botShieldCooldownTicks <= 0 && dist >= 2.8 && dist <= 3.4 && RANDOM.nextFloat() < 0.35F) {
            botShieldCooldownTicks = 24;
            startBotForcedShield(client, bot, 70);
        }
    }

    private void startBotForcedShield(Minecraft client, Player bot, int holdTicks) {
        if (isHoldingFood(bot)) return;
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

    private boolean isHoldingAxe(Player player) {
        if (player == null) return false;
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        return (!main.isEmpty() && (main.getItem() instanceof AxeItem || main.is(ItemTags.AXES)))
            || (!off.isEmpty() && (off.getItem() instanceof AxeItem || off.is(ItemTags.AXES)));
    }

    private boolean isWeaponItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return stack.is(ItemTags.SWORDS)
            || stack.is(ItemTags.AXES)
            || stack.getItem() instanceof MaceItem
            || stack.getItem() instanceof TridentItem
            || isSpearItem(stack);
    }

    private boolean isCobwebAt(Level level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.COBWEB);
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
            if (RANDOM.nextInt(3) == 0) {
                webJumpLeftActive = true;
                sendCommand(client, "player " + botName + " move left");
            } else {
                superSpacingMode = true;
                superSpacingBacking = false;
            }
        }

        if (webJumpLeftActive) {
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

    private boolean canUseCobwebByConservation(Player bot, CobwebType type) {
        int botWebs = getEffectiveCobwebCount(bot);
        if (botWebs <= 0) {
            return false;
        }

        if (botWebs <= 15) {
            return type == CobwebType.STUNWEB || type == CobwebType.HITWEB || type == CobwebType.HEADWEBBING || type == CobwebType.WEBBUBBLE;
        }

        if (botWebs <= 30) {
            return estimatedOpponentCobwebs <= botWebs + 4;
        }

        return true;
    }

    private void executeCob(Minecraft client, Player bot, Player opponent, BlockPos targetPos, CobwebType type) {
        if (!cobwebEnabled || cobwebCooldownTicks > 0) {
            return;
        }
        if (getEffectiveCobwebCount(bot) <= 0) {
            return;
        }
        if (!isInCobwebRange(bot, opponent)) {
            return;
        }
        if (client.level == null || !isSafeCobwebPos(bot, targetPos)) {
            return;
        }
        if (!canUseCobwebByConservation(bot, type)) {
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
        postCobwebAttackSuppressTicks = 8;
        sendCommand(client, "execute as " + botName + " at " + botName + " run rotate @s ~ 25");
        if (webSlot >= 1 && webSlot <= 9) {
            sendCommand(client, "player " + botName + " hotbar " + webSlot);
        }
        sendCommand(client, "setblock " + targetPos.getX() + " " + targetPos.getY() + " " + targetPos.getZ() + " minecraft:cobweb replace");
        sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + targetPos.getX() + " " + targetPos.getY() + " " + targetPos.getZ() + " 1.0 1.0");
    }

    private boolean isEntityShielding(Player p) {
        if (p == null || !p.isAlive()) return false;
        if (p.isBlocking()) return true;
        if (p.isUsingItem()) {
            return p.getMainHandItem().getItem() instanceof ShieldItem
                || p.getOffhandItem().getItem() instanceof ShieldItem;
        }
        return false;
    }

    private void executeCobwebAndGappleRetreat(Minecraft client, Player bot, Player opponent) {
        if (!isInCobwebRange(bot, opponent)) {
            return;
        }
        if (getEffectiveCobwebCount(bot) <= 0) {
            return;
        }

        int webSlot = consumeOneCobweb(bot);
        if (webSlot == -1) {
            return;
        }

        cobwebCooldownTicks = randomRange(40, 100);
        postCobwebAttackSuppressTicks = 8;
        sendCommand(client, "execute as " + botName + " at " + botName + " run rotate @s ~ 25");
        if (webSlot >= 1 && webSlot <= 9) {
            sendCommand(client, "player " + botName + " hotbar " + webSlot);
        }

        if (!isBotEntity(opponent) && !isRealPlayer(opponent)) {
            BlockPos webPos = getBehindOpponentPos(opponent, RANDOM.nextBoolean());
            if (isSafeCobwebPos(bot, webPos)
                && client.level != null && client.level.getBlockState(webPos).isAir() && !client.level.getBlockState(webPos.below()).isAir()) {
                sendCommand(client, "setblock " + webPos.getX() + " " + webPos.getY() + " " + webPos.getZ() + " minecraft:cobweb replace");
                sendCommand(client, "playsound minecraft:block.cobweb.place block @a " + webPos.getX() + " " + webPos.getY() + " " + webPos.getZ() + " 1.0 1.0");
            }
        }

        int gappleSlot = findHotbarSlot(bot, this::isGoldenApple);
        if (gappleSlot != -1) {
            sendCommand(client, "player " + botName + " hotbar " + gappleSlot);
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

    private void onBotHitOpponent(
        Minecraft client,
        Player bot,
        Player opponent,
        boolean isBotFalling
    ) {
        double dist = bot.distanceTo(opponent);

        if (dist <= 2.3 && RANDOM.nextFloat() < 0.70F) {
            startBotForcedShield(client, bot, 20);
        } else if (dist >= 2.5 && dist <= 3.0 && RANDOM.nextFloat() < 0.45F) {
            startBotForcedShield(client, bot, 8);
        }

        botHitCounter++;
        if (cobwebEnabled && getEffectiveCobwebCount(bot) > 0
            && botHitCounter >= nextHitwebThreshold && pendingHitwebTicks < 0 && isInCobwebRange(bot, opponent)) {
            botHitCounter = 0;
            nextHitwebThreshold = randomRange(4, 9);
            if (canUseCobwebByConservation(bot, CobwebType.HITWEB)) {
                pendingHitwebTicks = randomRange(3, 6);
                pendingHitwebBehindDown = RANDOM.nextBoolean();
            }
        }

        if (critEnabled && isBotFalling && !hitSelectHoldingAttack && canAttackSafely() && (clientTicks - lastCritHitTick) > 4) {
            lastCritHitTick = clientTicks;
            sendCommand(client, "player " + botName + " unsprint");
            tryAttackWithShieldDrop(client, bot, false);
        }

        // Stop move immediately after a hit + optional 1t-later backward tap-back on ground
        startPostHitStopAndTapBack(client, bot);

        if (!strafeEnabled) {
            return;
        }

        if (isHoldingFood(opponent)) {
            sendCommand(client, "player " + botName + " jump once");
            return;
        }

        if (strafeTicksRemaining <= 0) {
            triggerStrafe(opponent);
        }
    }

    private void scanBotInventoryCobwebs(Player bot) {
        trackedCobwebSlots.clear();
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.COBWEB) && stack.getCount() > 0) {
                trackedCobwebSlots.put(i, stack.getCount());
            }
        }
    }

    private int getEffectiveCobwebCount(Player bot) {
        if (bot == null) return 0;
        int total = 0;
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.COBWEB) && stack.getCount() > 0) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private int consumeOneCobweb(Player bot) {
        if (bot == null || getEffectiveCobwebCount(bot) <= 0) {
            return -1;
        }

        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.COBWEB) && stack.getCount() > 0) {
                stack.shrink(1);
                scanBotInventoryCobwebs(bot);
                return i + 1;
            }
        }

        for (int i = 9; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.COBWEB) && stack.getCount() > 0) {
                stack.shrink(1);
                scanBotInventoryCobwebs(bot);
                return 1;
            }
        }
        return -1;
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

    private boolean isGenerallyFacing(Player viewer, Entity target) {
        Vec3 eyePos = viewer.getEyePosition(1.0F);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        Vec3 toTarget = targetCenter.subtract(eyePos).normalize();
        Vec3 lookVec = viewer.getLookAngle().normalize();
        return lookVec.dot(toTarget) > 0.35;
    }

    private boolean isHoldingFood(Player player) {
        ItemStack mainHand = player.getMainHandItem();
        return !mainHand.isEmpty() && mainHand.has(DataComponents.FOOD);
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

    private void triggerStrafe(Player targetPlayer) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        if (postHitBackStep > 0) return;

        // Old strafing works 35% only and only when opponent's shield is disabled
        boolean oppShieldDisabled = targetPlayer != null && !isEntityShielding(targetPlayer);
        if (oppShieldDisabled && RANDOM.nextFloat() < 0.35F && RANDOM.nextBoolean()) {
            sendCommand(client, "player " + botName + " jump once");
            strafeForwardActive = false;
            strafeSideDir = null;
            strafeTicksRemaining = 0;
            return;
        }

        // Strafe left or right for 6-10 ticks (stops immediately on hit)
        strafeForwardActive = false;
        strafeSideDir = RANDOM.nextBoolean() ? "move left" : "move right";
        strafeTicksRemaining = randomRange(6, 10);
        sendCommand(client, "player " + botName + " " + strafeSideDir);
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

    private static void stopRandomWasd(Minecraft client) {
        if (randomWasdTicksRemaining > 0) {
            randomWasdTicksRemaining = 0;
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
        pendingCounterCobTicks = -1;
    }

    private static void stopContinuousJump(Minecraft client) {
        if (continuousJumpingForFood || continuousJumpingForRunner) {
            continuousJumpingForFood = false;
            continuousJumpingForRunner = false;
            if (client != null && client.player != null) {
                sendCommand(client, "player " + botName + " jump");
            }
        }
    }

    private static void cancelStrafe(Minecraft client) {
        boolean active = strafeTicksRemaining > 0 || strafeForwardActive || strafeSideDir != null;
        strafeForwardActive = false;
        strafeSideDir = null;
        strafeTicksRemaining = 0;
        resetForwardSpeedCap(client);
        if (active && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " move");
        }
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
            int y = 34;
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
                    .bounds(this.width / 2 - 100, y, 200, 18)
                    .build()
                );
                y += 20;
            }
        }

        @Override
        public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            this.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
            guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
            guiGraphics.drawCenteredString(this.font, Component.literal("Target Bot: " + botName), this.width / 2, 22, 0xAAAAAA);
            super.render(guiGraphics, mouseX, mouseY, partialTick);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
