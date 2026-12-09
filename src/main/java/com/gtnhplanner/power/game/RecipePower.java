package com.gtnhplanner.power.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.importer.game.GameIds;
import com.gtnhplanner.machines.game.WebCards;
import com.gtnhplanner.power.PowerRegistry;
import com.gtnhplanner.power.PowerResources;
import com.gtnhplanner.power.PowerSetting;
import com.gtnhplanner.power.PowerSource;
import com.gtnhplanner.power.sources.Reactors;

/**
 * NEI recipes whose card is a non-recipe machine here. The HTGR's NEI page (kubatech's HTGRRecipes map) shows each
 * fuel's whole making as one recipe: the dust it starts from in, and the mixture, the BISO and TRISO steps, the fuel,
 * the burned fuel and what that breaks down to all out. The reactor runs none of that: it takes the finished TRISO fuel
 * and gives back the burned fuel, as the HTGR card does (power/sources/Reactors, the website's HTGR). So a card from
 * that page is the HTGR card, burning the page's fuel.
 */
public final class RecipePower {

    /** kubatech's HTGR recipe map, as the game names it. */
    public static final String HTGR_MAP = "kubatech.htgrrecipes";

    /** A non-recipe machine at its settings. */
    public record Card(String source, Map<String, String> settings) {}

    /** The non-recipe machine an NEI recipe's card is, or null for a recipe card. */
    @Nullable
    public static Card of(final Node node) {
        if (!HTGR_MAP.equals(WebCards.mapId(node))) return null;
        final List<String> items = new ArrayList<>();
        for (final Port<?> port : node.outputs)
            if (port.getValue() instanceof final ItemStack stack && stack.getItem() != null)
                items.add(GameIds.itemId(stack));
        final String pebble = Reactors.htgrPebble(items);
        return pebble == null ? null : new Card(Reactors.HTGR, Map.of(Reactors.HTGR_PEBBLE, pebble));
    }

    /**
     * A generator's fuel page on the generator it runs on: that generator's card burning the recipe's fuel, at the
     * machine's tier, so it makes EU at the pair's real burn rate. The generator is the power source drawn as
     * {@code machine} (the same block, or a single block of the same family at another tier) with a setting whose
     * option is one of the recipe's inputs. Null when no power source matches: the card stays a recipe card.
     */
    @Nullable
    public static Card fuelCard(final Node node, final codechicken.nei.recipe.IRecipeHandler handler) {
        // The page's own machines: a fuel recipe has no result, so it cannot be found again by one to ask NEI.
        for (final codechicken.nei.PositionedStack ps : codechicken.nei.recipe.RecipeCatalysts
            .getRecipeCatalysts(handler)) {
            if (ps == null || ps.item == null) continue;
            final Card card = fuelCard(node, ps.item);
            if (card != null) return card;
        }
        return null;
    }

    /** As above, for one machine that runs the recipe. */
    @Nullable
    public static Card fuelCard(final Node node, @Nullable final ItemStack machine) {
        if (machine == null || machine.getItem() == null) return null;
        final List<String> fuels = inputIds(node);
        if (fuels.isEmpty()) return null;
        final boolean gtBlock = GameIds.itemId(machine)
            .startsWith(GT_MACHINES);
        for (final PowerSource source : PowerRegistry.sources()) {
            final ItemStack drawn = PowerPorts.machineStack(source.id());
            if (drawn == null || drawn.getItem() != machine.getItem()) continue;
            if (drawn.getItemDamage() != machine.getItemDamage()
                && !(gtBlock && com.gtnhplanner.ui.gt.GtMachines.sameFamily(drawn, machine))) continue;
            // Generators only: a boiler or heat exchanger page keeps its recipe card.
            final com.gtnhplanner.power.PowerModel defaults = defaults(source);
            if (defaults == null || !(defaults.euPerTick() > 0)) continue;
            Map<String, String> settings = fuelSetting(source, fuels);
            // A generator with no fuel to pick (a steam turbine) matches when what it burns is the recipe's.
            if (settings == null && burns(source, fuels)) settings = new HashMap<>();
            if (settings == null) continue;
            final String tier = tierOf(source, machine, gtBlock);
            if (tier != null) settings.put("tier", tier);
            return new Card(source.id(), settings);
        }
        return null;
    }

    /** GregTech's machine block, as {@link GameIds#itemId} names it. */
    private static final String GT_MACHINES = "gregtech:gt.blockmachines";

    /** The first select setting with an option that is one of the recipe's inputs: {id: option}, or null. */
    @Nullable
    private static Map<String, String> fuelSetting(final PowerSource source, final List<String> fuels) {
        for (final PowerSetting setting : source.settings()) {
            if (!(setting instanceof final PowerSetting.Select select) || "tier".equals(select.id())) continue;
            for (final PowerSetting.Option option : select.options()) {
                final PowerResources.Ref ref = PowerResources.resolve(option.key());
                if (ref == null || ref.id == null) continue;
                if (fuels.contains(key(ref.fluid(), ref.id))) {
                    final Map<String, String> settings = new HashMap<>();
                    settings.put(select.id(), option.key());
                    return settings;
                }
            }
        }
        return null;
    }

    /** Whether the source at its defaults burns one of the recipe's inputs. */
    private static boolean burns(final PowerSource source, final List<String> fuels) {
        final com.gtnhplanner.power.PowerModel model = defaults(source);
        if (model == null) return false;
        for (final com.gtnhplanner.power.PowerModel.Flow flow : model.inputs()) {
            final PowerResources.Ref ref = PowerResources.resolve(flow.name());
            if (ref != null && ref.id != null && fuels.contains(key(ref.fluid(), ref.id))) return true;
        }
        return false;
    }

    /** The source's model at its default settings, or null when it cannot be worked out. */
    @Nullable
    private static com.gtnhplanner.power.PowerModel defaults(final PowerSource source) {
        try {
            return source.compute(Map.of());
        } catch (final RuntimeException e) {
            return null;
        }
    }

    /** The machine's tier as the source's tier setting names it, or null when it has none or no such option. */
    @Nullable
    private static String tierOf(final PowerSource source, final ItemStack machine, final boolean gtBlock) {
        if (!gtBlock || !(source.setting("tier") instanceof final PowerSetting.Select select)) return null;
        final com.gtnhplanner.ui.gt.GtMachines.Kind kind = com.gtnhplanner.ui.gt.GtMachines.of(machine);
        if (kind == null || kind.multiblock() || kind.tier() < 0
            || kind.tier() >= com.gtnhplanner.ui.card.CardDefaults.TIERS.length) return null;
        final String tier = com.gtnhplanner.ui.card.CardDefaults.TIERS[kind.tier()];
        return select.has(tier) ? tier : null;
    }

    /** Each input as {@code fluid:<name>} or {@code item:<id>}; a filled container also as the fluid it holds. */
    private static List<String> inputIds(final Node node) {
        final List<String> ids = new ArrayList<>();
        for (final Port<?> port : node.inputs) {
            if (port.getValue() instanceof final FluidStack fluid && fluid.getFluid() != null)
                ids.add(key(true, fluid.getFluid().getName()));
            else if (port.getValue() instanceof final ItemStack stack && stack.getItem() != null) {
                ids.add(key(false, GameIds.itemId(stack)));
                final FluidStack held = FluidContainerRegistry.getFluidForFilledItem(stack);
                if (held != null && held.getFluid() != null) ids.add(key(true, held.getFluid().getName()));
            }
        }
        return ids;
    }

    private static String key(final boolean fluid, final String id) {
        return (fluid ? "fluid:" : "item:") + id.toLowerCase(Locale.ROOT);
    }

    private RecipePower() {}
}
