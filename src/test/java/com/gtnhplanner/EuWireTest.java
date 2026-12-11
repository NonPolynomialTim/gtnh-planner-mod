package com.gtnhplanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.MachineProfile;
import com.gtnhplanner.data.MachineProfileRegistry;
import com.gtnhplanner.data.effect.EffectResult;
import com.gtnhplanner.data.flowchart.Edge;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.flowchart.balancer.BalanceMode;
import com.gtnhplanner.data.flowchart.balancer.BalanceResult;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.properties.ResourceProperty;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.harness.TestIngredients;
import com.gtnhplanner.power.Energy;
import com.gtnhplanner.power.EuInput;
import com.gtnhplanner.power.PeakPower;
import com.gtnhplanner.power.PowerRegistry;
import com.gtnhplanner.power.PowerSource;

/**
 * A machine's EU input wired to a generator's EU output: the solver runs as many generators as the machines draw on
 * average, and those generators burn their exact fuel. Built by hand, without the game's registries.
 */
class EuWireTest {

    /** EU as the game types it, without loading the game's own resource types. */
    private static final ResourceProperty<Energy> EU = ResourceProperty.builder("power", new Energy(0))
        .amountExtractor(e -> (int) Math.round(e.perCraft))
        .connectionChecker((a, b) -> true)
        .displayFormatter(e -> Energy.NAME)
        .build();

    /** A machine profile whose every recipe draws {@link #EUT} EU/t over the recipe's own duration. */
    private static final String PROFILE = "test:eu";
    private static final long EUT = 120;

    private static void ensureProfile() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        if (MachineProfileRegistry.get(PROFILE) == null) MachineProfileRegistry.register(
            new MachineProfile(
                PROFILE,
                "EU test",
                List.of(),
                (s, ctx) -> new EffectResult(ctx.getOrDefault(GtnhFlowLoader.DURATION_TICKS, 1), EUT, 1)));
    }

    /** A machine of 100 ticks a craft drawing {@link #EUT} EU/t, its EU input last as EuInput puts it. */
    private static Node machine(final int count) {
        ensureProfile();
        final Node m = new Node(UUID.randomUUID(), 0, 0);
        m.machineName = "EBF";
        m.machineConfig.profileId = PROFILE;
        m.properties.put(GtnhFlowLoader.DURATION_TICKS, 100);
        m.inputs.add(TestIngredients.port("iron dust", 1));
        m.outputs.add(TestIngredients.port("steel ingot", 1));
        final Port<Energy> eu = new Port<>(EU, new Energy(1), 1f);
        eu.fromModel = true;
        m.inputs.add(eu);
        m.machineConfig.setMachineCount(count);
        m.setMachineCountFixed(true);
        m.setMachineCountExact(true);
        return m;
    }

    private static Node generator(final String sourceId, final Map<String, String> settings) {
        final Node gen = new Node(UUID.randomUUID(), 400, 0);
        gen.powerSource = sourceId;
        gen.powerSettings.putAll(settings);
        final PowerSource source = PowerRegistry.get(sourceId);
        gen.machineName = source.name();
        gen.powerModel = source.compute(settings);
        final double euPerSecond = gen.powerModel.euPerTick() * 20;
        final Port<Energy> eu = new Port<>(EU, new Energy(euPerSecond), 1f);
        eu.setExactAmount(euPerSecond);
        gen.outputs.add(eu);
        for (final var flow : gen.powerModel.inputs()) {
            final Port<?> in = TestIngredients.port(
                flow.name()
                    .toLowerCase(Locale.ROOT),
                1);
            in.setExactAmount(flow.perSecond());
            gen.inputs.add(in);
        }
        return gen;
    }

    @Test
    void wiredMachinesSizeTheGeneratorAndItsFuel() {
        final Graph g = new Graph("eu");
        final Node ebf = machine(3);
        final Node turbine = generator("gas-turbine", Map.of("tier", "LV", "fuel", "Benzene"));
        g.addNode(ebf);
        g.addNode(turbine);
        g.addEdge(new Edge(UUID.randomUUID(), turbine.id, ebf.id, 0, EuInput.index(ebf)));

        final BalanceResult result = Balancer.balance(g, BalanceMode.AUTO);

        final double perTurbine = turbine.powerModel.euPerTick();
        final double turbines = result.nodeBalances()
            .get(turbine.id)
            .operations();
        assertEquals(3 * EUT / perTurbine, turbines, 1e-4, "three machines' EU/t over one turbine's");
        final double fuel = turbine.powerModel.inputs()
            .get(0)
            .perSecond();
        assertEquals(
            turbines * fuel,
            result.nodeBalances()
                .get(turbine.id)
                .inputPerSecond(0),
            1e-3,
            "and they burn that many turbines' fuel");
        assertEquals(
            3 * EUT * 20,
            result.nodeBalances()
                .get(ebf.id)
                .inputPerSecond(EuInput.index(ebf)),
            1e-3,
            "the machines' EU input carries their draw, EU a second");
    }

    @Test
    void anUnwiredEuInputDrawsFromOutside() {
        final Graph g = new Graph("eu");
        final Node ebf = machine(2);
        g.addNode(ebf);

        final BalanceResult result = Balancer.balance(g, BalanceMode.AUTO);

        assertEquals(
            2,
            result.nodeBalances()
                .get(ebf.id)
                .operations(),
            1e-6,
            "the machines run as set, power or not");
    }

    @Test
    void aCardOnAnElectricMachineGetsAnEuInputBilledAtItsOwnDraw() {
        // A crop: no GregTech EU/t of its own, but its harvester draws, here 50 EU/t a crop by whole harvesters.
        // (Its EU input is made by hand, as machine() makes one: the game's EU type needs the game.)
        final Node crop = machine(4);
        try {
            assertFalse(EuInput.draws(crop), "no EU/t and no electric machine: no EU input");
            EuInput.electric = n -> n == crop;
            EuInput.eutPerMachine = n -> n == crop ? 50 : Double.NaN;
            assertTrue(EuInput.draws(crop), "an electric machine: an EU input");

            final Graph g = new Graph("eu");
            final Node turbine = generator("gas-turbine", Map.of("tier", "LV", "fuel", "Benzene"));
            g.addNode(crop);
            g.addNode(turbine);
            g.addEdge(new Edge(UUID.randomUUID(), turbine.id, crop.id, 0, EuInput.index(crop)));
            final BalanceResult result = Balancer.balance(g, BalanceMode.AUTO);
            assertEquals(
                4 * 50 * 20,
                result.nodeBalances()
                    .get(crop.id)
                    .inputPerSecond(EuInput.index(crop)),
                1e-3,
                "billed at its own 50 EU/t, not its effect's");
        } finally {
            EuInput.electric = n -> false;
            EuInput.eutPerMachine = n -> Double.NaN;
        }
    }

    @Test
    void thePeakRoundsEveryMachineUpAndSplitsByShare() {
        final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), gen = UUID.randomUUID(), other = UUID.randomUUID();
        // 2.4 machines at 120 EU/t peak as 3 (360 EU/t) and 0.5 at 480 as 1 (480): 840 EU/t at the peak.
        final List<PeakPower.Card> cards = List.of(
            new PeakPower.Card(a, false, 2.4, 120, 0, 0),
            new PeakPower.Card(b, false, 0.5, 480, 0, 0),
            new PeakPower.Card(gen, true, 1.25, 0, 410, 512.5),
            new PeakPower.Card(other, true, 1, 0, 32, 32));
        final Map<UUID, Integer> needs = PeakPower
            .needs(cards, List.of(new PeakPower.Wire(gen, a), new PeakPower.Wire(gen, b)));
        assertEquals(3, needs.get(gen), "840 EU/t over 410 a turbine is 2.05: three turbines");
        assertNull(needs.get(other), "a generator on no line runs no machines");
    }
}
