package dev.octocraft.world.law;

import static dev.octocraft.world.law.Mod.*;

import dev.octocraft.world.law.LawCategory.Scope;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Every law and level. Numbers are first-pass balance values (see docs/NATIONS.md). Every modifier is live: towns read
 * theirs through TownState.law, divisions through Division.law*, the treasury through Treasury, and political power,
 * war support and stability through LawService. RECRUITABLE is the share of all the nation's people (civilians and
 * soldiers) that may be in uniform: towns are small next to real nations, so the shares are larger than history's.
 */
public final class Laws {
    private Laws() {}

    private static LawLevel l(String id) {
        return new LawLevel(id);
    }

    // ---- national laws --------------------------------------------------------------------------------
    public static final LawCategory GOVERNMENT = new LawCategory("government", Scope.NATION, false, "constitutional_monarchy", 3,
            l("democracy").cost(150).mod(STABILITY, 0.15).mod(HAPPINESS, 0.10)
                    .mod(PP_GAIN, -0.25).mod(WAR_SUPPORT, -0.10),
            l("constitutional_monarchy").cost(150).mod(STABILITY, 0.10),
            l("absolute_monarchy").cost(150).mod(CONSTRUCTION, 0.15).mod(RESOURCE_OUTPUT, 0.10).mod(PP_GAIN, 0.25).mod(HAPPINESS, -0.05),
            l("plebiscitary_empire").cost(150).mod(PP_GAIN, 0.50).mod(WAR_SUPPORT, 0.10).mod(STABILITY, -0.05),
            l("military_junta").cost(150).mod(ORGANISATION, 0.10).mod(UNIT_EXPERIENCE, 0.10).mod(WAR_SUPPORT, 0.15)
                    .mod(CIV_OUTPUT, -0.10).mod(STABILITY, -0.10),
            // governments out of the tech tree's politics
            l("parliamentary_monarchy").idea().cost(150).mod(STABILITY, 0.15).mod(HAPPINESS, 0.05).mod(INCOME, 0.10).mod(PP_GAIN, -0.05),
            l("presidential_republic").idea().cost(150).mod(PP_GAIN, 0.30).mod(CIV_OUTPUT, 0.10).mod(WAR_SUPPORT, 0.05).mod(STABILITY, -0.05),
            l("parliamentary_republic").idea().cost(150).mod(STABILITY, 0.10).mod(HAPPINESS, 0.10).mod(INCOME, 0.10).mod(PP_GAIN, -0.10),
            l("federal_republic").idea().cost(150).mod(GROWTH, 0.15).mod(CONSTRUCTION, 0.15).mod(RESOURCE_OUTPUT, 0.05).mod(ORGANISATION, -0.05),
            l("democratic_republic").idea().cost(200).mod(HAPPINESS, 0.15).mod(STABILITY, 0.10).mod(CIV_OUTPUT, 0.10).mod(WORKER_SKILL, 0.10)
                    .mod(WAR_SUPPORT, -0.05),
            l("nation_state").idea().cost(150).mod(WAR_SUPPORT, 0.10).mod(STABILITY, 0.10).mod(UNIT_EXPERIENCE, 0.10).mod(GROWTH, 0.05),
            l("communism").idea().cost(200).mod(CIV_OUTPUT, 0.15).mod(CONSTRUCTION, 0.25).mod(RECRUITABLE, 0.05).mod(RESOURCE_OUTPUT, 0.10)
                    .mod(INCOME, -0.15),
            l("free_communes").idea().cost(150).mod(HAPPINESS, 0.20).mod(WORKER_SKILL, 0.15).mod(RESOURCE_OUTPUT, 0.15)
                    .mod(PP_GAIN, -0.30).mod(ORGANISATION, -0.05),
            l("social_democracy").idea().cost(200).mod(STABILITY, 0.15).mod(HAPPINESS, 0.15).mod(GROWTH, 0.20).mod(WORKER_SKILL, 0.10)
                    .mod(WAR_SUPPORT, -0.10),
            l("corporate_state").idea().cost(200).mod(INCOME, 0.20).mod(CIV_OUTPUT, 0.10).mod(STABILITY, 0.15).mod(PP_GAIN, -0.10),
            l("syndicalist_union").idea().cost(200).mod(CIV_OUTPUT, 0.20).mod(WORKER_SKILL, 0.20).mod(HAPPINESS, 0.05).mod(INCOME, -0.10),
            l("technocracy").idea().cost(200).mod(CONVERSION, 0.30).mod(CONSTRUCTION, 0.20).mod(RESOURCE_OUTPUT, 0.15).mod(WORKER_SKILL, 0.15)
                    .mod(HAPPINESS, -0.05),
            l("fascism").idea().cost(200).mod(MIL_OUTPUT, 0.20).mod(ORGANISATION, 0.15).mod(WAR_SUPPORT, 0.30).mod(PP_GAIN, 0.25)
                    .mod(HAPPINESS, -0.15).mod(GROWTH, -0.05));

    public static final LawCategory CONSCRIPTION = new LawCategory("conscription", Scope.NATION, false, "limited", 1,
            l("disarmed").cost(25).peace().mod(RECRUITABLE, 0.1).mod(WORKFORCE, 0.10).mod(STABILITY, 0.05),
            l("volunteer").cost(25).mod(RECRUITABLE, 0.2).mod(WORKFORCE, 0.05).mod(UNIT_EXPERIENCE, 0.10),
            l("limited").cost(25).mod(RECRUITABLE, 0.35),
            l("naval_levy").culture("dutch").cost(50).mod(RECRUITABLE, 0.4).mod(WORKFORCE, -0.02)
                    .mod(ORGANISATION, 0.05),
            l("reserve_army").culture("german").cost(50).mod(RECRUITABLE, 0.45).mod(WORKFORCE, -0.05)
                    .mod(TRAINING_SPEED, 0.10),
            l("mass_levy").culture("russian").cost(75).mod(RECRUITABLE, 0.55).mod(WORKFORCE, -0.10)
                    .mod(UNIT_QUALITY, -0.10),
            l("red_army").idea().government("communism").cost(75).mod(RECRUITABLE, 0.55).mod(WORKFORCE, -0.08)
                    .mod(ORGANISATION, 0.05),
            l("extensive").cost(50).warSupport(0.4).mod(RECRUITABLE, 0.42).mod(WORKFORCE, -0.05),
            l("service_by_requirement").cost(75).warSupport(0.6).mod(RECRUITABLE, 0.5).mod(WORKFORCE, -0.15)
                    .mod(STABILITY, -0.05),
            l("total_mobilisation").cost(100).war().warSupport(0.8).mod(RECRUITABLE, 0.65).mod(WORKFORCE, -0.35)
                    .mod(UNIT_QUALITY, -0.20).mod(STABILITY, -0.10));

    public static final LawCategory MILITARY_SPENDING = new LawCategory("military_spending", Scope.NATION, true, "standard", 1,
            l("minimal").cost(25).mod(DAILY_COST, 0.01).mod(TRAINING_SPEED, -0.10).mod(ORGANISATION, -0.05),
            l("low").cost(25).mod(DAILY_COST, 0.03).mod(TRAINING_SPEED, -0.05),
            l("standard").cost(25).mod(DAILY_COST, 0.06),
            l("high").cost(50).mod(DAILY_COST, 0.10).mod(TRAINING_SPEED, 0.10).mod(EQUIPMENT_UPKEEP, -0.10)
                    .mod(ORGANISATION, 0.05).mod(STABILITY, -0.03),
            l("wartime").cost(75).warSupport(0.5).mod(DAILY_COST, 0.15).mod(TRAINING_SPEED, 0.20)
                    .mod(EQUIPMENT_UPKEEP, -0.20).mod(ORGANISATION, 0.10).mod(SUPPLY, 0.05).mod(STABILITY, -0.08));

    public static final LawCategory INDUSTRY = new LawCategory("industrial_policy", Scope.NATION, false, "early_mobilisation", 1,
            l("civilian").cost(25).mod(MIL_OUTPUT, -0.30).mod(CIV_OUTPUT, 0.20).mod(HAPPINESS, 0.05),
            l("early_mobilisation").cost(25),
            l("partial_mobilisation").cost(50).warSupport(0.3).mod(MIL_OUTPUT, 0.15).mod(CIV_OUTPUT, -0.10)
                    .mod(CONVERSION, 0.10),
            l("import_substitution").culture("south_american").cost(50).mod(CIV_OUTPUT, 0.15).mod(CONSTRUCTION, 0.10),
            l("crown_manufactories").government("absolute_monarchy").cost(75).mod(MIL_OUTPUT, 0.10).mod(CIV_OUTPUT, 0.10)
                    .mod(CONSTRUCTION, 0.20).mod(HAPPINESS, -0.10),
            l("free_enterprise").idea().government("democratic_republic").cost(75).mod(CIV_OUTPUT, 0.20).mod(INCOME, 0.15)
                    .mod(CONSTRUCTION, 0.10).mod(MIL_OUTPUT, -0.10),
            l("planned_economy").idea().government("communism").cost(75).mod(MIL_OUTPUT, 0.15).mod(CIV_OUTPUT, 0.15)
                    .mod(CONSTRUCTION, 0.15).mod(HAPPINESS, -0.05),
            l("workers_management").idea().government("syndicalist_union").cost(75).mod(CIV_OUTPUT, 0.20).mod(WORKER_SKILL, 0.10)
                    .mod(HAPPINESS, 0.05).mod(MIL_OUTPUT, -0.05),
            l("scientific_management").idea().government("technocracy").cost(75).mod(MIL_OUTPUT, 0.15).mod(CIV_OUTPUT, 0.15)
                    .mod(CONVERSION, 0.20).mod(HAPPINESS, -0.05),
            l("war_corporations").idea().government("fascism").cost(75).mod(MIL_OUTPUT, 0.35).mod(CONVERSION, 0.25)
                    .mod(CIV_OUTPUT, -0.10).mod(HAPPINESS, -0.05),
            l("war_economy").cost(75).warSupport(0.5).mod(MIL_OUTPUT, 0.30).mod(CIV_OUTPUT, -0.25).mod(CONVERSION, 0.25),
            l("total_war").cost(100).war().mod(MIL_OUTPUT, 0.50).mod(CIV_OUTPUT, -0.40).mod(CONVERSION, 0.50)
                    .mod(STABILITY, -0.10).mod(HAPPINESS, -0.10));

    /** Trade laws are soft: they never change who you may trade with (trade is goods for goods, no money). */
    public static final LawCategory TRADE = new LawCategory("trade", Scope.NATION, false, "export_focus", 1,
            l("free_trade").cost(50).mod(CONSTRUCTION, 0.10).mod(RESOURCE_OUTPUT, -0.05),
            l("export_focus").cost(25).mod(CONSTRUCTION, 0.05),
            l("merchant_fleet").culture("italian").cost(50)
                    .mod(SUPPLY, 0.05),
            l("protectionism").cost(25).mod(RESOURCE_OUTPUT, 0.05),
            l("autarky").cost(50).mod(RESOURCE_OUTPUT, 0.15).mod(CONSTRUCTION, -0.10));

    public static final LawCategory TAXATION = new LawCategory("taxation", Scope.NATION, false, "medium_taxes", 1,
            l("low_taxes").cost(25).mod(INCOME, -0.20).mod(HAPPINESS, 0.10).mod(GROWTH, 0.10),
            l("medium_taxes").cost(25),
            l("high_taxes").cost(25).mod(INCOME, 0.20).mod(HAPPINESS, -0.10).mod(GROWTH, -0.05),
            l("very_high_taxes").cost(50).mod(INCOME, 0.35).mod(HAPPINESS, -0.20).mod(GROWTH, -0.10).mod(STABILITY, -0.05));

    public static final LawCategory TRAINING = new LawCategory("military_training", Scope.NATION, false, "basic_training", 1,
            l("minimal_training").cost(25).mod(TRAINING_SPEED, 0.30).mod(UNIT_EXPERIENCE, -0.10),
            l("basic_training").cost(25),
            l("methodical_battle").culture("french").cost(50).mod(ORGANISATION, 0.10).mod(UNIT_QUALITY, 0.05)
                    .mod(TRAINING_SPEED, -0.10),
            l("winter_warfare").culture("swedish").cost(50).mod(UNIT_EXPERIENCE, 0.10).mod(SUPPLY, 0.10)
                    .mod(TRAINING_SPEED, -0.05),
            l("desert_corps").culture("ottoman").cost(50).mod(UNIT_EXPERIENCE, 0.10).mod(SUPPLY, 0.10)
                    .mod(TRAINING_SPEED, -0.05),
            l("expeditionary_training").culture("british").cost(50).mod(UNIT_EXPERIENCE, 0.10).mod(SUPPLY, 0.10)
                    .mod(TRAINING_SPEED, -0.05),
            l("light_infantry_school").culture("japanese").cost(50).mod(UNIT_EXPERIENCE, 0.10).mod(SUPPLY, 0.10)
                    .mod(TRAINING_SPEED, -0.05),
            l("banner_garrisons").culture("chinese").cost(50).mod(ORGANISATION, 0.10).mod(SUPPLY, 0.10)
                    .mod(TRAINING_SPEED, -0.05),
            l("volunteer_regiments").culture("american").cost(50).mod(TRAINING_SPEED, 0.20).mod(RECRUITABLE, 0.10)
                    .mod(UNIT_EXPERIENCE, -0.05),
            l("grenz_infantry").culture("austrian").cost(50).mod(UNIT_EXPERIENCE, 0.10).mod(ORGANISATION, 0.05)
                    .mod(TRAINING_SPEED, -0.05),
            l("guerrilla_tradition").culture("spanish").cost(50).mod(UNIT_EXPERIENCE, 0.10).mod(SUPPLY, 0.15)
                    .mod(ORGANISATION, -0.05),
            l("party_militia").idea().government("fascism").cost(50).mod(TRAINING_SPEED, 0.25).mod(ORGANISATION, 0.10)
                    .mod(UNIT_QUALITY, -0.05),
            l("advanced_training").cost(50).mod(TRAINING_SPEED, -0.15).mod(UNIT_EXPERIENCE, 0.10).mod(DAILY_COST, 0.01),
            l("elite_training").cost(75).mod(TRAINING_SPEED, -0.30).mod(UNIT_EXPERIENCE, 0.25).mod(UNIT_QUALITY, 0.05)
                    .mod(DAILY_COST, 0.03));

    public static final LawCategory PUBLIC_SERVICES = new LawCategory("public_services", Scope.NATION, true, "standard_services", 1,
            l("minimal_services").cost(25).mod(DAILY_COST, 0.01).mod(GROWTH, -0.10).mod(HAPPINESS, -0.10),
            l("standard_services").cost(25).mod(DAILY_COST, 0.04),
            l("expanded_services").cost(50).mod(DAILY_COST, 0.08).mod(GROWTH, 0.10).mod(HAPPINESS, 0.10)
                    .mod(WORKER_SKILL, 0.10),
            l("universal_services").cost(75).mod(DAILY_COST, 0.12).mod(GROWTH, 0.20).mod(HAPPINESS, 0.15)
                    .mod(WORKER_SKILL, 0.20).mod(STABILITY, 0.05),
            l("welfare_state").idea().government("social_democracy").cost(75).mod(DAILY_COST, 0.12).mod(GROWTH, 0.30).mod(HAPPINESS, 0.20)
                    .mod(WORKER_SKILL, 0.25).mod(STABILITY, 0.10));

    /**
     * Labour: free labour, serfdom or slavery (decision 5 of the 1830s conversion). Bound labour drives the plantations
     * and mines harder and costs the towns happiness and skill. Abolition is for good: once a nation that held
     * serfs or slaves enacts free labour, neither can come back (LawService.blocker, "labour_abolished").
     */
    public static final LawCategory LABOUR = new LawCategory("labour", Scope.NATION, false, "free_labour", 2,
            l("free_labour").cost(100),
            l("serfdom").cost(50).peace().mod(RESOURCE_OUTPUT, 0.10).mod(RECRUITABLE, 0.05).mod(GROWTH, -0.05)
                    .mod(WORKER_SKILL, -0.10).mod(STABILITY, -0.03),
            l("slavery").cost(50).peace().mod(RESOURCE_OUTPUT, 0.20).mod(WORKFORCE, 0.10).mod(HAPPINESS, -0.10)
                    .mod(WORKER_SKILL, -0.10).mod(STABILITY, -0.05));

    // ---- faction (alliance) laws, set by the faction leader ---------------------------------------------
    public static final LawCategory COMMAND = new LawCategory("faction_command", Scope.FACTION, false, "independent_command", 1,
            l("independent_command").cost(25),
            l("joint_staff").cost(50).members(2).mod(ORGANISATION, 0.05),
            l("unified_command").cost(100).members(3).mod(ORGANISATION, 0.10).mod(SUPPLY, 0.05).mod(STABILITY, -0.03));

    public static final LawCategory LOGISTICS = new LawCategory("faction_logistics", Scope.FACTION, false, "separate_supply", 1,
            l("separate_supply").cost(25),
            l("shared_depots").cost(50).members(2).mod(SUPPLY, 0.10),
            l("pooled_logistics").cost(100).members(3).mod(SUPPLY, 0.20).mod(DAILY_COST, 0.02));

    public static final LawCategory MARKET = new LawCategory("faction_market", Scope.FACTION, false, "separate_markets", 1,
            l("separate_markets").cost(25),
            l("preferential_trade").cost(50).members(2),
            l("common_market").cost(100).members(3).mod(CONSTRUCTION, 0.05)
                    .mod(RESOURCE_OUTPUT, -0.05));

    public static final List<LawCategory> NATIONAL = List.of(GOVERNMENT, CONSCRIPTION, MILITARY_SPENDING, INDUSTRY,
            TRADE, TAXATION, TRAINING, PUBLIC_SERVICES, LABOUR);
    public static final List<LawCategory> FACTION = List.of(COMMAND, LOGISTICS, MARKET);

    @Nullable
    public static LawCategory category(String id) {
        for (LawCategory c : NATIONAL) if (c.id.equals(id)) return c;
        for (LawCategory c : FACTION) if (c.id.equals(id)) return c;
        return null;
    }
}
