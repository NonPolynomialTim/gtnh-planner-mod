package com.gtnhplanner.power;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * How many generators a power line needs at its peak. The solver balances averages, so wires and fuel carry the
 * average draw; at the peak every whole machine on the line runs at once (the overview's Peak). A power line is the
 * cards joined by EU wires. Its peak is split over its generators by their share of the average they make, and each
 * needs enough whole machines to cover its part. Pure: the board gives it the solved cards and the wires.
 */
public final class PeakPower {

    /**
     * One card on the board. A generator makes {@code madePerMachine} EU/t per machine and {@code made} EU/t in all on
     * average; a machine draws {@code euPerTick} per machine and runs {@code machines} of them on average.
     */
    public record Card(UUID id, boolean generator, double machines, double euPerTick, double madePerMachine,
        double made) {}

    /** An EU wire, from the card that makes it to the card that draws it. */
    public record Wire(UUID from, UUID to) {}

    private PeakPower() {}

    /** Per generator on a line that also runs machines: the generators it takes to cover its share of the peak. */
    public static Map<UUID, Integer> needs(final List<Card> cards, final List<Wire> wires) {
        final Map<UUID, Card> byId = new HashMap<>();
        for (final Card c : cards) byId.put(c.id(), c);
        final Map<UUID, UUID> parent = new HashMap<>();
        for (final Wire w : wires) {
            if (!byId.containsKey(w.from()) || !byId.containsKey(w.to())) continue;
            union(parent, w.from(), w.to());
        }
        final Map<UUID, List<Card>> lines = new HashMap<>();
        for (final UUID id : parent.keySet()) lines.computeIfAbsent(find(parent, id), k -> new ArrayList<>())
            .add(byId.get(id));
        final Map<UUID, Integer> out = new HashMap<>();
        for (final List<Card> line : lines.values()) {
            double peak = 0, made = 0;
            final List<Card> generators = new ArrayList<>();
            for (final Card c : line) {
                if (c.generator()) {
                    generators.add(c);
                    made += Math.max(0, c.made());
                } else peak += Math.max(0, c.euPerTick()) * Math.ceil(Math.max(0, c.machines()) - 1e-9);
            }
            if (generators.isEmpty() || !(peak > 0)) continue;
            for (final Card g : generators) {
                if (!(g.madePerMachine() > 0)) continue;
                final double share = made > 0 ? Math.max(0, g.made()) / made : 1.0 / generators.size();
                out.put(g.id(), (int) Math.ceil(peak * share / g.madePerMachine() - 1e-9));
            }
        }
        return out;
    }

    private static UUID find(final Map<UUID, UUID> parent, final UUID id) {
        UUID root = id;
        while (!parent.get(root)
            .equals(root)) root = parent.get(root);
        return root;
    }

    private static void union(final Map<UUID, UUID> parent, final UUID a, final UUID b) {
        parent.putIfAbsent(a, a);
        parent.putIfAbsent(b, b);
        final UUID ra = find(parent, a), rb = find(parent, b);
        if (!ra.equals(rb)) parent.put(ra, rb);
    }
}
