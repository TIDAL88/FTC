package ctc.commands

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.impl.campaign.ids.MemFlags
import com.fs.starfarer.api.impl.campaign.intel.PersonBountyIntel
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BarEventManager
import data.scripts.SWPModPlugin
import data.scripts.campaign.intel.SWP_IBBIntel
import data.scripts.campaign.intel.SWP_IBBIntel.FamousBountyStage
import data.scripts.campaign.intel.SWP_IBBTracker
import data.scripts.campaign.intel.bar.events.SWP_IBBBarEventCreator
import org.lazywizard.console.BaseCommand.CommandContext
import org.lazywizard.console.BaseCommand.CommandResult
import org.lazywizard.console.BaseCommandWithSuggestion
import org.lazywizard.console.Console
import org.magiclib.bounty.ActiveBounty
import org.magiclib.bounty.MagicBountyCoordinator
import org.magiclib.bounty.MagicBountyLoader

class StartMagicBounty : BaseCommandWithSuggestion {
    override fun runCommand(args: String, context: CommandContext): CommandResult {
        Common.campaignOnly(context)?.let { return it }
        val coordinator = MagicBountyCoordinator.getInstance()
        val parts = Common.tokens(args)
        val keys = (MagicBountyLoader.BOUNTIES.keys + coordinator.activeBounties.keys).toSortedSet()
        if (parts.isEmpty()) {
            Console.showMessage("Bounty board bounties (${keys.size}):")
            for (key in keys) Console.showMessage("  $key  ${status(coordinator, key)}")
            return CommandResult.SUCCESS
        }
        val force = parts.drop(1).any { it.equals("force", true) }
        val query = parts[0]
        val key = keys.firstOrNull { it.equals(query, true) } ?: keys.filter { it.contains(query, true) }.let {
            if (it.size > 1) {
                Console.showMessage("'$query' matches several bounties: ${it.joinToString(", ")}")
                return CommandResult.ERROR
            }
            it.firstOrNull()
        }
        if (key == null) {
            Console.showMessage("No Bounty board bounty matches '$query'. Run 'startmagicbounty' to list them.")
            return CommandResult.ERROR
        }
        val existing = coordinator.getActiveBounty(key)
        val done = coordinator.completedBounties.contains(key)
        if ((existing != null && existing.stage != ActiveBounty.Stage.NotAccepted) || done) {
            if (!force) {
                Console.showMessage("'$key' is ${status(coordinator, key)}. Add 'force' to reset and start it again.")
                return CommandResult.ERROR
            }
            coordinator.resetBounty(key)
        }
        val spec = MagicBountyLoader.BOUNTIES[key]
        if (spec == null) {
            Console.showMessage("'$key' cannot be used.")
            return CommandResult.ERROR
        }
        val bounty = coordinator.getActiveBounty(key) ?: coordinator.createActiveBounty(key, spec)
        if (bounty == null) {
            Console.showMessage("Could not create bounty")
            return CommandResult.ERROR
        }
        if (bounty.stage == ActiveBounty.Stage.NotAccepted) {
            bounty.acceptBounty(Common.player(), spec.job_reputation_reward, spec.job_forFaction)
        }
        val fleet = bounty.fleet
        Console.showMessage(
            "Started '$key': ${spec.job_name ?: key}. Target fleet '${fleet.name}' in ${
                Common.locationName(
                    fleet
                )
            }."
        )
        return CommandResult.SUCCESS
    }

    private fun status(coordinator: MagicBountyCoordinator, key: String): String {
        val active = coordinator.getActiveBounty(key)
        return when {
            active != null -> "active (${active.stage.name})"
            coordinator.completedBounties.contains(key) -> "completed"
            else -> "available"
        }
    }

    override fun getSuggestions(parameter: Int, previous: List<String>, context: CommandContext): List<String> =
        when (parameter) {
            0 -> (MagicBountyLoader.BOUNTIES.keys + MagicBountyCoordinator.getInstance().activeBounties.keys).sorted()
            1 -> listOf("force")
            else -> emptyList()
        }
}

object Ibb {
    fun tracker(): SWP_IBBTracker? = SWP_IBBTracker.getTracker()

    fun stages(): List<FamousBountyStage> = FamousBountyStage.entries

    fun title(stage: FamousBountyStage): String =
        "${stage.firstName} ${stage.lastName}".trim() + " (${stage.flagshipName})"

    fun status(tracker: SWP_IBBTracker, stage: FamousBountyStage): String = when {
        !stage.mod.isLoaded -> "needs ${stage.mod.name.lowercase()}"
        tracker.isStageComplete(stage) -> "completed"
        tracker.isStageBegun(stage) -> "active"
        tracker.isStagePosted(stage) -> "posted at a bar"
        else -> "available"
    }

    fun find(query: String): FamousBountyStage? {
        val all = stages()
        query.toIntOrNull()?.let { return all.getOrNull(it) }
        return all.firstOrNull { it.name.equals(query, true) || it.name.equals("STAGE_$query", true) }
            ?: all.firstOrNull {
                it.flagshipName.replace(' ', '_').equals(query, true) || it.lastName.equals(
                    query,
                    true
                )
            }
            ?: all.firstOrNull {
                it.name.contains(query, true) || it.flagshipName.replace(' ', '_').contains(query, true)
            }
    }

    fun makeBarEventInstant() {
        val manager = BarEventManager.getInstance() ?: return
        manager.setTimeout(SWP_IBBBarEventCreator::class.java, 0f)
        for (creator in manager.creators) {
            if (creator is SWP_IBBBarEventCreator) creator.createInstantly = true
        }
    }
}

class StartIBB : BaseCommandWithSuggestion {
    override fun runCommand(args: String, context: CommandContext): CommandResult {
        if (!isSWPEnabled) {
            Console.showMessage("SWP is not enabled!")
            return CommandResult.ERROR
        }
        Common.campaignOnly(context)?.let { return it }
        val tracker = Ibb.tracker()
        if (tracker == null) {
            Console.showMessage("IBBs disabled.")
            return CommandResult.ERROR
        }
        tracker.refresh()
        val query = args.trim()
        if (query.isEmpty()) {
            Console.showMessage("IBB bounties:")
            Ibb.stages().forEachIndexed { i, stage ->
                Console.showMessage(
                    "  $i  ${
                        stage.name.removePrefix("STAGE_").lowercase()
                    }  ${Ibb.title(stage)}  [${Ibb.status(tracker, stage)}]"
                )
            }
            if (!SWPModPlugin.isIBBEnabled()) Console.showMessage("IBBs are disabled.")
            return CommandResult.SUCCESS
        }
        val target = Ibb.find(query)
        if (target == null) {
            Console.showMessage("No IBB bounty matches '$query'. Run the command 'startibb' to list them.")
            return CommandResult.ERROR
        }
        if (!tracker.isStageAllowed(target)) {
            Console.showMessage("${Ibb.title(target)} ${Ibb.status(tracker, target)}.")
            return CommandResult.ERROR
        }
        if (tracker.isStageBegun(target) && !tracker.isStageComplete(target)) {
            Console.showMessage("${Ibb.title(target)} is already active.")
            return CommandResult.ERROR
        }

        val parked = ArrayList<Triple<FamousBountyStage, Boolean, Boolean>>()
        for (stage in Ibb.stages()) {
            if (stage == target || !tracker.isStageAllowed(stage)) continue
            if (tracker.isStageComplete(stage) || tracker.isStageRepicked(stage)) continue
            parked.add(Triple(stage, tracker.isStageBegun(stage), tracker.isStagePosted(stage)))
            tracker.reportStageRepicked(stage)
        }
        tracker.reportStageExpired(target)

        val intel = SWP_IBBIntel()
        try {
            intel.init()
        } finally {
            for ((stage, begun, posted) in parked) {
                tracker.reportStageExpired(stage)
                if (begun) tracker.reportStageBegan(stage)
                if (posted) tracker.reportStagePosted(stage)
            }
        }
        if (intel.stage != target || intel.isDone) {
            Console.showMessage("Could not setup the bounty.")
            return CommandResult.ERROR
        }
        intel.start()
        if (intel.isDone) {
            Console.showMessage("Bounty could not be spawned.")
            return CommandResult.ERROR
        }
        Global.getSector().intelManager.addIntel(intel)
        val fleet = Bounties.fleetOf(intel.person)
        val where = fleet?.let { " in ${Common.locationName(it)}" } ?: ""
        Console.showMessage("Started IBB bounty ${Ibb.title(target)}$where.")
        return CommandResult.SUCCESS
    }

    override fun getSuggestions(parameter: Int, previous: List<String>, context: CommandContext): List<String> =
        if (parameter == 0) Ibb.stages().map { it.name.removePrefix("STAGE_").lowercase() } else emptyList()
}

class ResetIBB : BaseCommandWithSuggestion {
    override fun runCommand(args: String, context: CommandContext): CommandResult {
        if (!isSWPEnabled) {
            Console.showMessage("SWP is not enabled!")
            return CommandResult.ERROR
        }
        Common.campaignOnly(context)?.let { return it }
        val tracker = Ibb.tracker()
        if (tracker == null) {
            Console.showMessage("IBBs are disabled.")
            return CommandResult.ERROR
        }
        val endActive = args.trim().equals("end", true)
        var ended = 0
        if (endActive) {
            for (plugin in Global.getSector().intelManager.getIntel(SWP_IBBIntel::class.java)) {
                val intel = plugin as SWP_IBBIntel
                if (intel.isEnding || intel.isEnded) continue
                Bounties.fleetOf(intel.person)?.let { if (it.isAlive) it.despawn() }
                intel.endMission(true)
                ended++
            }
        }
        tracker.reset()
        tracker.refresh()
        Ibb.makeBarEventInstant()
        Console.showMessage("IBB progress reset, bounties available again" + if (endActive) " ($ended active bounty ended)." else ".")
        if (!endActive) Console.showMessage("Kept active bounties.")
        return CommandResult.SUCCESS
    }

    override fun getSuggestions(parameter: Int, previous: List<String>, context: CommandContext): List<String> =
        if (parameter == 0) listOf("end") else emptyList()
}

object Bounties {
    data class Target(val name: String, val source: String, val fleet: CampaignFleetAPI)

    fun allFleets(): List<CampaignFleetAPI> {
        val sector = Global.getSector()
        val locations = sector.starSystems + listOf(sector.hyperspace)
        return locations.flatMap { it.fleets }
    }

    fun fleetOf(person: PersonAPI?): CampaignFleetAPI? {
        if (person == null) return null
        return allFleets().firstOrNull { it.commander === person || it.flagship?.captain === person }
    }

    private fun clean(text: String?): String? = text?.trim()?.takeIf { it.isNotEmpty() }

    fun collect(): List<Target> {
        val found = LinkedHashMap<CampaignFleetAPI, Pair<String, String>>()
        fun add(fleet: CampaignFleetAPI?, name: String?, source: String) {
            if (fleet == null || !fleet.isAlive || fleet.containingLocation == null || fleet === Common.player()) return
            found.putIfAbsent(fleet, (clean(name) ?: clean(fleet.name) ?: "Unnamed fleet") to source)
        }
        runCatching {
            for (bounty in MagicBountyCoordinator.getInstance().activeBounties.values) {
                if (bounty.stage != ActiveBounty.Stage.Accepted) continue
                add(bounty.fleet, clean(bounty.spec.job_name) ?: clean(bounty.spec.fleet_name), "MagicLib")
            }
        }
        if (isSWPEnabled) {
            runCatching {
                for (plugin in Global.getSector().intelManager.getIntel(SWP_IBBIntel::class.java)) {
                    val intel = plugin as SWP_IBBIntel
                    if (intel.isEnding || intel.isEnded) continue
                    add(fleetOf(intel.person), intel.stage?.let { Ibb.title(it) } ?: intel.person?.name?.fullName, "IBB")
                }
            }
        }
        for (plugin in Global.getSector().intelManager.getIntel(PersonBountyIntel::class.java)) {
            val intel = plugin as PersonBountyIntel
            if (intel.isEnding || intel.isEnded) continue
            add(intel.fleet, intel.person?.name?.fullName, "Person bounty")
        }
        for (fleet in allFleets()) {
            if (!fleet.memoryWithoutUpdate.getBoolean(MemFlags.ENTITY_MISSION_IMPORTANT)) continue
            add(fleet, fleet.commander?.takeIf { !it.isDefault }?.name?.fullName, "Mission target")
        }
        val seen = HashMap<String, Int>()
        return found.map { (fleet, info) ->
            val count = seen.merge(info.first.lowercase(), 1, Int::plus)!!
            val name = if (count > 1) "${info.first} #$count" else info.first
            Target(name, info.second, fleet)
        }
    }
}

class BountyTeleport : BaseCommandWithSuggestion {
    override fun runCommand(args: String, context: CommandContext): CommandResult {
        Common.campaignOnly(context)?.let { return it }
        val targets = Bounties.collect()
        if (targets.isEmpty()) {
            Console.showMessage("No active bounty fleets found.")
            return CommandResult.SUCCESS
        }
        val query = args.trim()
        if (query.isEmpty()) {
            Console.showMessage("Active bounties:")
            targets.forEach { t ->
                Console.showMessage("  ${t.name}  [${t.source}]  -  ${t.fleet.name} in ${Common.locationName(t.fleet)}")
            }
            Console.showMessage("Use 'bountytp <bounty name>' to jump to one.")
            return CommandResult.SUCCESS
        }
        val target = targets.firstOrNull { it.name.equals(query, true) }
            ?: targets.filter { it.name.contains(query, true) }.let { matches ->
                if (matches.size > 1) {
                    Console.showMessage("'$query' matches several bounties: ${matches.joinToString(", ") { it.name }}")
                    return CommandResult.ERROR
                }
                matches.firstOrNull()
            }
            ?: targets.firstOrNull { it.fleet.name.contains(query, true) }
        if (target == null) {
            Console.showMessage("No active bounty matches '$query'.")
            return CommandResult.ERROR
        }
        Common.teleportTo(target.fleet)
        Console.showMessage("Teleported next to ${target.name} (${target.fleet.name}) in ${Common.locationName(target.fleet)}.")
        return CommandResult.SUCCESS
    }

    override fun getSuggestions(parameter: Int, previous: List<String>, context: CommandContext): List<String> =
        if (parameter == 0 && context.isInCampaign) Bounties.collect().map { it.name } else emptyList()
}


private val isSWPEnabled: Boolean get() = Global.getSettings().modManager.isModEnabled("swp")
