package com.gtnhplanner.ui.card;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.provider.GTKeys;
import com.gtnhplanner.power.game.RecipePower;
import com.gtnhplanner.ui.gt.GtMachines;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.RecipeCatalysts;

/**
 * The machines a recipe can go on the board with, as the plan button's menu offers them: GregTech's electric single
 * blocks as one choice whose tier follows the recipe, each multiblock and steam machine on its own, and any other
 * mod's machines as NEI lists them.
 */
public final class MachineChoices {

    /** One way to run a recipe. {@code key} is what is remembered for its tab: {@link #SINGLES} or an item key. */
    public record Choice(String key, ItemStack machine, String label, String detail) {}

    /** The single blocks' choice: the tier is the recipe's, whichever machine that is. */
    public static final String SINGLES = "singles";

    private MachineChoices() {}

    /**
     * A new card's node for an NEI recipe, set up as every new card is, on {@code choice}; without one, on the machine
     * last picked for its tab, else the first choice.
     */
    public static Node newNode(final IRecipeHandler handler, final int recipeIndex, @Nullable final Choice choice) {
        final Node node = new Node(handler, recipeIndex, 0, 0);
        // A recipe whose machine is a non-recipe machine here (the HTGR's fuel pages): that machine's card, at the
        // settings it was last left at, the recipe's own over them.
        final com.gtnhplanner.power.game.RecipePower.Card power = com.gtnhplanner.power.game.RecipePower.of(node);
        if (power != null)
            return Node.power(power.source(), SettingMemory.powerSettings(power.source(), power.settings()), 0, 0);
        CardDefaults.apply(node);
        final RecipePower.Card fuel = fuel(node, handler, choice);
        if (fuel != null)
            return Node.power(fuel.source(), SettingMemory.powerSettings(fuel.source(), fuel.settings()), 0, 0);
        Choice use = choice;
        if (use == null) {
            final List<Choice> all = of(node);
            use = find(all, MachinePicks.get(handler));
            // A lone machine outside GregTech: the card keeps the recipe's own name, as it always has.
            if (use == null && !all.isEmpty() && (gregtech(node) || all.size() > 1)) use = all.get(0);
        }
        if (use != null) {
            // A bee's housing is a setting of its card (BeeCards); any other machine is the card's machine.
            final com.gtnhplanner.machines.Bees.Housing housing = com.gtnhplanner.machines.game.BeeCards.isBee(node)
                ? com.gtnhplanner.machines.game.BeeCards.housingOf(use.machine())
                : null;
            if (housing != null) node.machineConfig.setString(com.gtnhplanner.machines.Bees.HOUSING, housing.key());
            else CardDefaults.useMachine(node, use.machine(), gregtech(node));
        }
        SettingMemory.applyTo(node);
        CardDefaults.seedHatches(node);
        com.gtnhplanner.nei.FavoriteInputs.apply(node);
        return node;
    }

    /**
     * A generator's fuel page on a generator the planner models: that generator's card, burning this fuel, so it makes
     * EU at the pair's burn rate (a recipe card would burn the fuel for nothing). On {@code choice}; without one, on
     * the machine last picked for the tab, else the first of the page's machines that is a generator here. Null for
     * any other recipe.
     */
    @Nullable
    private static RecipePower.Card fuel(final Node node, final IRecipeHandler handler, @Nullable final Choice choice) {
        if (choice != null) return RecipePower.fuelCard(node, choice.machine());
        final RecipePower.Card first = RecipePower.fuelCard(node, handler);
        if (first == null) return null;
        final Choice last = find(fuelChoices(node, handler), MachinePicks.get(handler));
        final RecipePower.Card picked = last == null ? null : RecipePower.fuelCard(node, last.machine());
        return picked != null ? picked : first;
    }

    /** What a recipe could run on, in NEI's order; for a generator's fuel, the page's generators the planner models. */
    public static List<Choice> of(final IRecipeHandler handler, final int recipeIndex) {
        final Node probe = new Node(handler, recipeIndex, 0, 0);
        CardDefaults.apply(probe);
        if (RecipePower.fuelCard(probe, handler) != null) return fuelChoices(probe, handler);
        return of(probe);
    }

    /** Whether the recipe is a fuel that a generator here burns, so it goes on the board as that generator's card. */
    public static boolean makesGenerator(final IRecipeHandler handler, final int recipeIndex) {
        final Node probe = new Node(handler, recipeIndex, 0, 0);
        CardDefaults.apply(probe);
        return RecipePower.fuelCard(probe, handler) != null;
    }

    /**
     * A fuel page's machines that are generators here, folded as any recipe's are. Read from the page itself: a fuel
     * has no result to find its recipe again by, so {@link CardModel#catalystsOf} knows none.
     */
    private static List<Choice> fuelChoices(final Node node, final IRecipeHandler handler) {
        final List<ItemStack> generators = new ArrayList<>();
        for (final PositionedStack ps : RecipeCatalysts.getRecipeCatalysts(handler))
            if (ps != null && ps.item != null && RecipePower.fuelCard(node, ps.item) != null) generators.add(ps.item);
        return of(node, generators);
    }

    private static List<Choice> of(final Node node) {
        if (com.gtnhplanner.machines.game.BeeCards.isBee(node)) {
            // A bee lives in a housing of the card's choosing, whatever NEI lists for its page.
            final List<Choice> out = new ArrayList<>();
            for (final ItemStack m : com.gtnhplanner.machines.game.BeeCards.housingChoices())
                out.add(new Choice(CardDefaults.itemKey(m), m, m.getDisplayName(), ""));
            return out;
        }
        return of(node, CardModel.catalystsOf(node));
    }

    private static List<Choice> of(final Node node, final List<ItemStack> catalysts) {
        final boolean gt = gregtech(node);
        final int recipeTier = gt ? CardDefaults.recipeTier(euPerTick(node)) : 0;
        final List<Choice> out = new ArrayList<>();
        int singlesAt = -1, singleTier = -1;
        ItemStack single = null;
        for (final ItemStack m : catalysts) {
            // The Auto Workbench on a crafting card folds into one choice as GregTech's single blocks do.
            final GtMachines.Kind kind = gt || com.gtnhplanner.machines.game.AutoWorkbench.is(m) ? GtMachines.of(m)
                : null;
            if (kind != null && !kind.multiblock() && !kind.steam() && kind.tier() >= 0) {
                if (singlesAt < 0) {
                    singlesAt = out.size();
                    out.add(null);
                }
                if (single == null || better(kind.tier(), singleTier, recipeTier)) {
                    single = m;
                    singleTier = kind.tier();
                }
                continue;
            }
            final String key = CardDefaults.itemKey(m);
            if (find(out, key) != null) continue;
            final String detail = kind == null ? "" : kind.steam() ? "Steam" : "Multiblock";
            out.add(new Choice(key, m, m.getDisplayName(), detail));
        }
        if (singlesAt >= 0) {
            final String tier = singleTier < CardDefaults.TIERS.length ? CardDefaults.TIERS[singleTier] : "";
            out.set(singlesAt, new Choice(SINGLES, single, single.getDisplayName(), tier));
        }
        return out;
    }

    /** The choice with {@code key}, or null. */
    @Nullable
    public static Choice find(final List<Choice> choices, @Nullable final String key) {
        if (key == null) return null;
        for (final Choice c : choices) if (c != null && key.equals(c.key())) return c;
        return null;
    }

    /**
     * Whether tier {@code a} beats {@code b} for a recipe of tier {@code r}: the lowest that runs it, else the highest.
     */
    private static boolean better(final int a, final int b, final int r) {
        if (a >= r != b >= r) return a >= r;
        return a >= r ? a < b : a > b;
    }

    private static boolean gregtech(final Node node) {
        return CardModel.GT_PROFILE.equals(node.machineConfig.profileId);
    }

    private static long euPerTick(final Node node) {
        final Object eut = node.properties.get(GTKeys.EU_PER_TICK);
        return eut instanceof final Number n ? n.longValue() : 0;
    }
}
