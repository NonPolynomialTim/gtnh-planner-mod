package com.gtnhplanner.power;

import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import javax.annotation.Nullable;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.provider.GTKeys;

/**
 * The EU a recipe card draws, as an input port a generator's EU output wires to. It is always a card's last input, so
 * the indexes of the recipe's own ports (and the wires on them) never move. Its amount is a placeholder: the solver
 * prices it at the card's effect (EU/t times ticks a craft, {@link #perCraft}), so it follows the card's tier and
 * overclocks without a refresh. Unwired, the card draws from outside the plan, as every card did before.
 *
 * <p>
 * Model-made ({@link Port#fromModel}): plans posted to the library or the website carry no EU input, which the
 * website's recipes do not have.
 */
public final class EuInput {

    /**
     * Whether a card runs on a steam machine (set by the game side): a steam machine bills steam, so its EU input
     * carries nothing.
     */
    public static Predicate<Node> steam = node -> false;

    /**
     * Whether a card with no GregTech EU/t of its own still runs on an electric machine (set by the game side): a
     * crop's harvester, a bee in the Industrial Apiary, a crafting recipe on the Auto Workbench.
     */
    public static Predicate<Node> electric = node -> false;

    /**
     * EU/t one machine of a card draws where its effect does not say it (set by the game side): a crop's share of its
     * whole harvesters. NaN takes the effect's.
     */
    public static ToDoubleFunction<Node> eutPerMachine = node -> Double.NaN;

    private EuInput() {}

    /** Puts the EU input last on a recipe card that draws EU, and takes it off one that does not. */
    public static void sync(final Node node) {
        if (node.isPower()) return;
        node.inputs.removeIf(EuInput::is);
        if (draws(node)) node.inputs.add(port());
    }

    /**
     * Whether a recipe card draws EU: a GregTech recipe with EU/t (a steam machine's too, priced at 0), or a card on an
     * electric machine ({@link #electric}).
     */
    public static boolean draws(final Node node) {
        if (node.isPower()) return false;
        if (node.properties.get(GTKeys.EU_PER_TICK) instanceof final Number eut && eut.longValue() > 0) return true;
        try {
            return electric.test(node);
        } catch (final RuntimeException e) {
            return false;
        }
    }

    /** Whether a port carries EU. */
    public static boolean is(@Nullable final Port<?> port) {
        return port != null && port.getValue() instanceof Energy;
    }

    /** The index of a recipe card's EU input, or -1. */
    public static int index(final Node node) {
        if (node.isPower()) return -1;
        for (int i = 0; i < node.inputs.size(); i++) if (is(node.inputs.get(i))) return i;
        return -1;
    }

    /**
     * EU one craft of the card costs (energy a tick times the craft's ticks), spread over its parallels: the solver
     * multiplies a port's amount by the parallels, as it does every port's.
     */
    public static double perCraft(final double energyPerTick, final double durationTicks, final int parallels) {
        if (!(energyPerTick > 0) || !(durationTicks > 0)) return 0;
        return energyPerTick * durationTicks / Math.max(1, parallels);
    }

    private static Port<Energy> port() {
        final Port<Energy> port = new Port<>(RecipePropertyAPI.POWER, new Energy(1), 1f);
        port.fromModel = true;
        return port;
    }
}
