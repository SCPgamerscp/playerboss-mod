package com.playerboss.event;

import com.playerboss.command.PlayerBossCommand;
import com.playerboss.data.BossEntry;
import com.playerboss.data.PlayerBossSavedData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingUseTotemEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class PlayerBossEvents {

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        PlayerBossCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        PlayerBossSavedData data = PlayerBossSavedData.get(player.server);
        BossEntry entry = data.getBoss(player.getUUID());
        if (entry == null) {
            return;
        }

        // Keep boss bar HP bar smoothly synced every tick.
        data.syncProgressOnly(player, entry);

        // Refresh stats, permanent buffs, and boss bar viewers every 10 ticks (0.5s).
        if (player.tickCount % 10 == 0) {
            data.applyBossMaxHealth(player, false);
            data.ensureBossBuffs(player);
            data.syncBossBar(player, entry);
        }
    }

    @SubscribeEvent
    public void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!event.getItem().is(Items.MILK_BUCKET)) {
            return;
        }
        PlayerBossSavedData data = PlayerBossSavedData.get(player.server);
        if (data.isBoss(player.getUUID())) {
            // Immediately reapply boss buffs after milk clears effects.
            data.ensureBossBuffs(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onUseTotem(LivingUseTotemEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        PlayerBossSavedData data = PlayerBossSavedData.get(player.server);
        if (data.isBoss(player.getUUID())) {
            // Cancel vanilla totem handling so LivingDeathEvent performs the full-HP phase transition instead.
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PlayerBossSavedData data = PlayerBossSavedData.get(player.server);
        if (!data.isBoss(player.getUUID())) {
            return;
        }

        // Check for Totem of Undying anywhere in inventory (unless killed by /kill or void bypass).
        if (!event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY) && consumeTotemFromInventory(player)) {
            event.setCanceled(true);
            data.advancePhaseOnTotem(player);
            return;
        }

        // No totem remaining: boss is defeated.
        data.handleBossDefeat(player);
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerBossSavedData.get(player.server).onPlayerLogin(player);
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerBossSavedData data = PlayerBossSavedData.get(player.server);
            BossEntry entry = data.getBoss(player.getUUID());
            if (entry != null) {
                data.applyBossMaxHealth(player, false);
                data.ensureBossBuffs(player);
                data.syncBossBar(player, entry);
            }
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        PlayerBossSavedData.get(event.getServer()).disposeAllBossBars();
    }

    private static boolean consumeTotemFromInventory(ServerPlayer player) {
        Inventory inv = player.getInventory();

        // 1. Check offhand first
        for (int i = 0; i < inv.offhand.size(); i++) {
            ItemStack stack = inv.offhand.get(i);
            if (stack.is(Items.TOTEM_OF_UNDYING)) {
                stack.shrink(1);
                return true;
            }
        }

        // 2. Check currently selected mainhand slot
        ItemStack mainHand = inv.getSelected();
        if (mainHand.is(Items.TOTEM_OF_UNDYING)) {
            mainHand.shrink(1);
            return true;
        }

        // 3. Check all main inventory slots (hotbar + storage)
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack stack = inv.items.get(i);
            if (stack.is(Items.TOTEM_OF_UNDYING)) {
                stack.shrink(1);
                return true;
            }
        }

        return false;
    }
}
