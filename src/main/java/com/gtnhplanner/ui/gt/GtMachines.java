package com.gtnhplanner.ui.gt;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineBronze;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;

/**
 * What kind of GregTech machine a catalyst stack is: a multiblock, or a single block of some tier. Only touch this
 * class when GregTech is loaded.
 */
public final class GtMachines {

    /**
     * {@code tier} is GregTech's index (0 = ULV, 1 = LV, ...) or -1 when unknown; {@code steam} for the steam line,
     * which runs on steam rather than EU: the bronze and steel single blocks, and the steam multiblocks.
     */
    public record Kind(boolean multiblock, int tier, boolean steam) {}

    /** The website's isSteamMachineHandler: every steam machine is named "Steam ..." or "High Pressure ...". */
    private static final java.util.regex.Pattern STEAM = java.util.regex.Pattern
        .compile("\\bsteam\\b|\\bhigh pressure\\b", java.util.regex.Pattern.CASE_INSENSITIVE);

    private GtMachines() {}

    public static Kind of(final ItemStack stack) {
        if (stack == null) return null;
        try {
            if (Block.getBlockFromItem(stack.getItem()) != GregTechAPI.sBlockMachines) return null;
            final int meta = stack.getItemDamage();
            if (meta < 0 || meta >= GregTechAPI.METATILEENTITIES.length) return null;
            final IMetaTileEntity mte = GregTechAPI.METATILEENTITIES[meta];
            if (mte instanceof MTEMultiBlockBase) return new Kind(
                true,
                -1,
                STEAM.matcher(stack.getDisplayName())
                    .find());
            if (mte instanceof final MTETieredMachineBlock tiered) return new Kind(false, tiered.mTier, mte instanceof MTEBasicMachineBronze);
        } catch (final LinkageError e) {
            return null;
        }
        return null;
    }

    /**
     * Whether two catalyst stacks are one machine family: the same block, or GregTech single blocks of one class at any
     * tier (a Basic and a Turbo Gas Turbine).
     */
    public static boolean sameFamily(final ItemStack a, final ItemStack b) {
        if (a == null || b == null || a.getItem() != b.getItem()) return false;
        if (a.getItemDamage() == b.getItemDamage()) return true;
        try {
            if (Block.getBlockFromItem(a.getItem()) != GregTechAPI.sBlockMachines) return false;
            final IMetaTileEntity x = mte(a.getItemDamage()), y = mte(b.getItemDamage());
            return x instanceof MTETieredMachineBlock && y instanceof MTETieredMachineBlock
                && x.getClass() == y.getClass();
        } catch (final LinkageError e) {
            return false;
        }
    }

    private static IMetaTileEntity mte(final int meta) {
        return meta < 0 || meta >= GregTechAPI.METATILEENTITIES.length ? null : GregTechAPI.METATILEENTITIES[meta];
    }
}
