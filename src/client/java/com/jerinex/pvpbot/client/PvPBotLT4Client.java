package com.jerinex.pvpbot.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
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

    // Spacing / low-HP cobweb + gapple retreat state
    private static final int SPACING_COOLDOWN_TICKS = 400; // 20 seconds
    private static int spacingCooldownRemaining = 0;
    private static int cobwebDelayTicks = -1;
    private static boolean spacingRetreatingWithGapple = false;
    private static int gappleRetreatTicks = 0;

    // Cobweb, hitweb & stunweb state
    private static final Map<Integer, Integer> trackedCobwebSlots = new HashMap<>();
    private static int estimatedOpponentCobwebs = 64;
    private static int cobwebCooldownTicks = 0;
    private static int botHitCounter = 0;
    private static int nextHitwebThreshold = 6; // rolls 4..9
    private static int pendingHitwebTicks = -1;
    private static boolean pendingHitwebBehindDown = false;
    private static boolean pendingStunWeb = false;
    private static boolean prevOpponentOnGround = true;

    // Shieldbreak (3-tick axe hotbar spam + attack once after 2nd tick) & stun state
    private static boolean wasBotShielding = false;
    private static int shieldBreakHotbarTicksLeft = 0;
    private static int shieldBreakAxeSlot = -1;
    private static int shieldBreakAttackTickCounter = -1;
    private static int lastShieldBreakTick = -100;
    private static int stunFollowUpTicks = -1;
    private static int lastShieldFlashTick = -100;

    // Food buff trigger tracking
    private static boolean wasHoldingGapples = false;
    private static boolean wasHoldingOtherFood = false;
    private static int foodBuffCooldownTicks = 0;

    // Aggro state
    private static int aggroTicksRemaining = 0;
    private static int aggroCooldownTicks = 80;
    private static boolean aggroStrafeRight = true;
    private static int lastAggroMoveTick = -100;
    private static int lastAggroHitTick = -100;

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
        if (wasBotShielding && client != null && client.player != null) {
            sendCommand(client, "effect clear " + botName + " minecraft:slowness");
        }
        if (spacingRetreatingWithGapple && client != null && client.player != null) {
            sendCommand(client, "player " + botName + " use");
            sendCommand(client, "player " + botName + " move");
        }
        wasBotShielding = false;
        shieldBreakHotbarTicksLeft = 0;
        shieldBreakAxeSlot = -1;
        shieldBreakAttackTickCounter = -1;
        spacingRetreatingWithGapple = false;
        gappleRetreatTicks = 0;
        cobwebDelayTicks = -1;
        stunFollowUpTicks = -1;
        pendingHitwebTicks = -1;
        pendingStunWeb = false;
        wasHoldingGapples = false;
        wasHoldingOtherFood = false;
        foodBuffCooldownTicks = 0;
        spacingCooldownRemaining = 0;
        cobwebCooldownTicks = 0;
        aggroTicksRemaining = 0;
        aggroCooldownTicks = 80;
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
        lastShieldBreakTick = -100;
        lastShieldFlashTick = -100;
        lastAggroMoveTick = -100;
        lastAggroHitTick = -100;
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(
                ClientCommandManager.literal("bot")
                    .then(toggleBranch("strafe", val -> {
                        strafeEnabled = val;
                        if (!val) {
                            cancelStrafe(Minecraft.getInstance());
                            stopContinuousJump(Minecraft.getInstance());
                        }
                    }))
                    .then(toggleBranch("crit", val -> critEnabled = val))
                    .then(toggleBranch("spacing", val -> {
                        spacingEnabled = val;
                        if (!val && spacingRetreatingWithGapple) {
                            spacingRetreatingWithGapple = false;
                            sendCommand(Minecraft.getInstance(), "player " + botName + " use");
                            sendCommand(Minecraft.getInstance(), "player " + botName + " move");
                        }
                    }))
                    .then(toggleBranch("shieldbreak", val -> {
                        shieldBreakEnabled = val;
                        shieldBreakHotbarTicksLeft = 0;
                        shieldBreakAttackTickCounter = -1;
                        if (!val && wasBotShielding) {
                            wasBotShielding = false;
                            sendCommand(Minecraft.getInstance(), "effect clear " + botName + " minecraft:slowness");
                        }
                    }))
                    .then(toggleBranch("stun", val -> stunEnabled = val))
                    .then(toggleBranch("aggro", val -> {
                        aggroEnabled = val;
                        if (!val) {
                            aggroTicksRemaining = 0;
                            if (continuousJumpingForAggro) {
                                continuousJumpingForAggro = false;
                                sendCommand(Minecraft.getInstance(), "player " + botName + " jump");
                            }
                            sendCommand(Minecraft.getInstance(), "player " + botName + " move");
                        }
                    }))
                    .then(toggleBranch("cobweb", val -> {
                        cobwebEnabled = val;
                        if (!val) {
                            clearWebCombatStates(Minecraft.getInstance());
                        }
                    }))
                    .then(ClientCommandManager.literal("name")
                        .then(ClientCommandManager.argument("botname", StringArgumentType.word())
                            .executes(ctx -> {
                                botName = StringArgumentType.getString(ctx, "botname");
                                lockedOpponentUuid = null;
                                trackedCobwebSlots.clear();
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

            // Advance 3-tick axe hotbar spam & attack once after the 2nd tick
            tickShieldBreakSequence(client);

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

            // Shieldbreak logic
            if (shieldBreakEnabled) {
                handleShieldBreakLogic(client, bot, opponent);
            } else if (wasBotShielding) {
                wasBotShielding = false;
                sendCommand(client, "effect clear " + botName + " minecraft:slowness");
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

            // Aggro hit jump-crit
            if (aggroEnabled && aggroTicksRemaining > 0 && botTookDamage && (clientTicks - lastAggroHitTick) > 4) {
                lastAggroHitTick = clientTicks;
                sendCommand(client, "player " + botName + " jump once");
                sendCommand(client, "player " + botName + " attack once");
            }

            // Spacing trigger on low-HP hit (<= 4 hearts, opponent has more HP, <= 4 blocks)
            if (spacingEnabled && botTookDamage && cobwebDelayTicks < 0 && !spacingRetreatingWithGapple && spacingCooldownRemaining <= 0) {
                if (opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 4.0 && bot.getHealth() <= 8.0F && opponent.getHealth() > bot.getHealth()) {
                    if (hasAnyCobweb(bot) && canUseCobwebByConservation(CobwebType.SPACING_LOW_HP)) {
                        cobwebDelayTicks = 3;
                        spacingCooldownRemaining = SPACING_COOLDOWN_TICKS;
                    }
                }
            }

            // Aggro mode tick logic
            if (aggroEnabled) {
                handleAggroLogic(client, bot, opponent, isBotFalling);
            } else if (aggroTicksRemaining > 0) {
                aggroTicksRemaining = 0;
                if (continuousJumpingForAggro) {
                    continuousJumpingForAggro = false;
                    sendCommand(client, "player " + botName + " jump");
                }
                sendCommand(client, "player " + botName + " move");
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

            if (spacingRetreatingWithGapple || webJumpLeftActive || superSpacingMode) {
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

    private void handleAutomaticFoodBuffs(Minecraft client, Player bot) {
        boolean holdingGapple = isHoldingGoldenApple(bot);
        boolean holdingOtherFood = !holdingGapple && isHoldingFood(bot);

        if (holdingGapple) {
            if (!wasHoldingGapples && foodBuffCooldownTicks <= 0) {
                wasHoldingGapples = true;
                wasHoldingOtherFood = false;
                foodBuffCooldownTicks = 20;
                // Resistance 2 for 1s, Regeneration 2 for 2s, Saturation 255 for 1s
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
                // Saturation 255 for 1s, Regeneration 2 for 3s, Resistance 1 for 1s
                sendCommand(client, "effect give " + botName + " minecraft:saturation 1 254 true");
                sendCommand(client, "effect give " + botName + " minecraft:regeneration 3 1 true");
                sendCommand(client, "effect give " + botName + " minecraft:resistance 1 0 true");
            }
        } else {
            wasHoldingOtherFood = false;
        }
    }

    private void tickShieldBreakSequence(Minecraft client) {
        if (shieldBreakHotbarTicksLeft > 0 && shieldBreakAxeSlot > 0) {
            sendCommand(client, "player " + botName + " hotbar " + shieldBreakAxeSlot);
            shieldBreakHotbarTicksLeft--;
            if (shieldBreakHotbarTicksLeft == 0) {
                shieldBreakAxeSlot = -1;
            }
        }

        if (shieldBreakAttackTickCounter > 0) {
            shieldBreakAttackTickCounter--;
            if (shieldBreakAttackTickCounter == 0 && shieldBreakEnabled) {
                sendCommand(client, "player " + botName + " attack once");
                if (stunEnabled) {
                    stunFollowUpTicks = randomRange(1, 3);
                    if (cobwebEnabled) {
                        pendingStunWeb = true;
                    }
                }
            }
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
        int botWebs = getTotalTrackedCobwebs();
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

    // COB routine: look down, equip cobweb, attack once, require target == air and below != air, setblock + sound, -1 cobweb
    private void executeCob(Minecraft client, Player bot, BlockPos targetPos, CobwebType type) {
        if (!cobwebEnabled || cobwebCooldownTicks > 0) {
            return;
        }
        if (client.level == null || bot.distanceToSqr(Vec3.atCenterOf(targetPos)) > 16.0) {
            return;
        }
        if (!hasAnyCobweb(bot) || !canUseCobwebByConservation(type)) {
            return;
        }

        // Must replace air and must have a non-air block under it (never float mid-air)
        if (!client.level.getBlockState(targetPos).isAir() || client.level.getBlockState(targetPos.below()).isAir()) {
            return;
        }

        int webSlot = consumeOneCobweb(bot);
        if (webSlot == -1) {
            return;
        }

        cobwebCooldownTicks = randomRange(40, 100); // 2 - 5 seconds cooldown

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

        // Flash drop shield when locked opponent swings within reach while bot is shielding
        if (isShielding && opponent != null && opponent.isAlive() && (clientTicks - lastShieldFlashTick) > 6) {
            if (opponent.swinging && bot.distanceTo(opponent) <= 3.6) {
                lastShieldFlashTick = clientTicks;
                sendCommand(client, "player " + botName + " use once");
            }
        }

        // Only detect locked opponent shielding within 4 blocks while bot isn't shielding
        if (!isShielding && opponent != null && opponent.isAlive() && opponent.isBlocking()) {
            if (bot.distanceTo(opponent) <= 4.0 && shieldBreakAttackTickCounter < 0 && (clientTicks - lastShieldBreakTick) > 8) {
                int axeSlot = resolveAxeHotbarSlot(bot);
                lastShieldBreakTick = clientTicks;
                shieldBreakAxeSlot = axeSlot;
                shieldBreakHotbarTicksLeft = 3; // Spam hotbar <axeSlot> for 3 ticks
                shieldBreakAttackTickCounter = 3; // Attack once after the 2nd tick (on tick 3 while holding axe)
            }
        }
    }

    private int resolveAxeHotbarSlot(Player bot) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && (stack.getItem() instanceof AxeItem || stack.is(ItemTags.AXES))) {
                return i + 1;
            }
        }
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && (stack.getItem() instanceof AxeItem || stack.is(ItemTags.AXES))) {
                return (i % 9) + 1;
            }
        }
        return 3;
    }

    private void handleAggroLogic(Minecraft client, Player bot, Player opponent, boolean isBotFalling) {
        if (aggroTicksRemaining <= 0) {
            if (continuousJumpingForAggro) {
                continuousJumpingForAggro = false;
                sendCommand(client, "player " + botName + " jump");
            }

            if (aggroCooldownTicks > 0) {
                aggroCooldownTicks--;
                return;
            }

            boolean opponentLow = opponent != null && opponent.getHealth() <= 10.0F;
            boolean opponentAggressive = opponent != null && (opponent.swinging || isAllowedStrafeHand(opponent));
            int chanceBound = (opponentLow || opponentAggressive) ? 25 : 65;

            if (RANDOM.nextInt(chanceBound) == 0) {
                aggroTicksRemaining = randomRange(60, 120); // 3 - 6 seconds
                aggroCooldownTicks = randomRange(100, 180);
                aggroStrafeRight = RANDOM.nextBoolean();
                continuousJumpingForAggro = true;
                sendCommand(client, "player " + botName + " jump continuous");
            } else {
                aggroCooldownTicks = 10;
            }
            return;
        }

        aggroTicksRemaining--;

        if (!continuousJumpingForAggro) {
            continuousJumpingForAggro = true;
            sendCommand(client, "player " + botName + " jump continuous");
        }

        boolean opponentLow = opponent != null && opponent.getHealth() <= 8.0F;
        boolean opponentRunningAway = opponent != null
            && bot.distanceTo(opponent) >= 4.0
            && bot.distanceTo(opponent) <= 10.0
            && !isLookingAt(opponent, bot);

        if (opponentLow || opponentRunningAway) {
            sendCommand(client, "player " + botName + " move");
        } else if ((clientTicks - lastAggroMoveTick) >= 2) {
            lastAggroMoveTick = clientTicks;
            if (RANDOM.nextInt(8) == 0) {
                aggroStrafeRight = !aggroStrafeRight;
            }
            sendCommand(client, "player " + botName + (aggroStrafeRight ? " move right" : " move left"));
        }

        if (!isBotFalling) {
            sendCommand(client, "player " + botName + " attack");
        } else if (opponent != null && opponent.isAlive() && bot.distanceTo(opponent) <= 3.7 && (clientTicks - lastAggroHitTick) >= 5) {
            lastAggroHitTick = clientTicks;
            sendCommand(client, "player " + botName + " unsprint");
            sendCommand(client, "player " + botName + " attack once");
        }

        if (aggroTicksRemaining == 0) {
            continuousJumpingForAggro = false;
            sendCommand(client, "player " + botName + " jump");
            sendCommand(client, "player " + botName + " move");
        }
    }

    private void executeCobwebAndGappleRetreat(Minecraft client, Player bot, Player opponent) {
        if (!hasAnyCobweb(bot) || opponent == null || !opponent.isAlive() || bot.distanceTo(opponent) > 4.0) {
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
        botHitCounter++;
        if (cobwebEnabled && botHitCounter >= nextHitwebThreshold && pendingHitwebTicks < 0 && bot.distanceTo(opponent) <= 4.0) {
            botHitCounter = 0;
            nextHitwebThreshold = randomRange(4, 9);
            if (canUseCobwebByConservation(CobwebType.HITWEB) && hasAnyCobweb(bot)) {
                pendingHitwebTicks = randomRange(3, 6);
                pendingHitwebBehindDown = RANDOM.nextBoolean();
            }
        }

        if (critEnabled && isBotFalling && (clientTicks - lastCritHitTick) > 4) {
            lastCritHitTick = clientTicks;
            sendCommand(client, "player " + botName + " unsprint");
            sendCommand(client, "player " + botName + " attack once");
        }

        if (aggroEnabled && aggroTicksRemaining > 0 && (clientTicks - lastAggroHitTick) > 4) {
            lastAggroHitTick = clientTicks;
            sendCommand(client, "player " + botName + " jump once");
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
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.COBWEB)) {
                trackedCobwebSlots.put(i + 1, stack.getCount());
            }
        }
    }

    private int getTotalTrackedCobwebs() {
        int total = 0;
        for (int count : trackedCobwebSlots.values()) {
            total += Math.max(0, count);
        }
        return total;
    }

    private boolean hasAnyCobweb(Player bot) {
        for (int i = 0; i < 9; i++) {
            if (bot.getInventory().getItem(i).is(Items.COBWEB)) {
                return true;
            }
        }
        return getTotalTrackedCobwebs() > 0;
    }

    private int consumeOneCobweb(Player bot) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.COBWEB)) {
                int slot = i + 1;
                int nextCount = Math.max(0, stack.getCount() - 1);
                if (nextCount == 0) {
                    trackedCobwebSlots.remove(slot);
                } else {
                    trackedCobwebSlots.put(slot, nextCount);
                }
                return slot;
            }
        }

        for (Map.Entry<Integer, Integer> entry : trackedCobwebSlots.entrySet()) {
            if (entry.getValue() > 0) {
                int next = entry.getValue() - 1;
                if (next <= 0) {
                    trackedCobwebSlots.remove(entry.getKey());
                } else {
                    entry.setValue(next);
                }
                return entry.getKey();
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

    private void clearWebCombatStates(Minecraft client) {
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
        if (pendingStrafeStopCommand != null && client != null && client.player != null) {
            sendCommand(client, pendingStrafeStopCommand);
        }
        pendingStrafeStopCommand = null;
        strafeTicksRemaining = 0;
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
