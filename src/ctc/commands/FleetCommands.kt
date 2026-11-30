package ctc.commands

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.campaign.FleetAssignment
import com.fs.starfarer.api.campaign.LocationAPI
import com.fs.starfarer.api.campaign.SectorAPI
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.combat.ShipVariantAPI
import com.fs.starfarer.api.fleet.FleetMemberType
import com.fs.starfarer.api.impl.campaign.ids.MemFlags
import com.fs.starfarer.api.loading.VariantSource
import org.lazywizard.console.BaseCommand.CommandContext
import org.lazywizard.console.BaseCommand.CommandResult
import org.lazywizard.console.BaseCommandWithSuggestion
import org.lazywizard.console.Console

class ShipSnapshot(
    val variant: ShipVariantAPI,
    val shipName: String?,
    val captain: PersonAPI?,
    val flagship: Boolean
)

class FleetSnapshot(
    val factionId: String,
    val name: String,
    val commander: PersonAPI?,
    val station: Boolean,
    val ships: List<ShipSnapshot>,
    val flags: Map<String, Any>
) {
    fun describe(): String {
        val faction = Global.getSector().getFaction(factionId)?.displayName ?: factionId
        val lead = ships.firstOrNull { it.flagship }?.shipName?.let { ", flagship $it" } ?: ""
        val tag = if (station) " [station]" else ""
        return "$name ($faction, ${ships.size} ships$lead)$tag"
    }
}

object Snapshots {
    private val KEPT_FLAGS = setOf(
        MemFlags.FLEET_FIGHT_TO_THE_LAST,
        MemFlags.MEMORY_KEY_FLEET_TYPE,
        MemFlags.MEMORY_KEY_LOW_REP_IMPACT,
        MemFlags.MEMORY_KEY_NO_REP_IMPACT,
        MemFlags.NON_HOSTILE_OVERRIDES_MAKE_HOSTILE
    )

    private var sector: SectorAPI? = null
    private val byLocation = HashMap<String, List<FleetSnapshot>>()

    private fun current(): HashMap<String, List<FleetSnapshot>> {
        val now = Global.getSector()
        if (sector !== now) {
            byLocation.clear()
            sector = now
        }
        return byLocation
    }

    fun get(location: LocationAPI): List<FleetSnapshot>? = current()[location.id]

    fun take(location: LocationAPI): List<FleetSnapshot> {
        val player = Common.player()
        val result = ArrayList<FleetSnapshot>()
        for (fleet in location.fleets) {
            if (fleet === player || !fleet.isAlive) continue
            val ships = fleet.fleetData.membersListCopy
                .filter { !it.isFighterWing }
                .map { ShipSnapshot(it.variant.clone(), it.shipName, it.captain?.takeIf { c -> !c.isDefault }, it.isFlagship) }
            if (ships.isEmpty()) continue
            val memory = fleet.memoryWithoutUpdate
            val flags = HashMap<String, Any>()
            for (key in memory.keys) {
                if (!key.startsWith($$"$cfai_") && key !in KEPT_FLAGS) continue
                val value = memory.get(key) ?: continue
                if (value is Boolean || value is String || value is Number) flags[key] = value
            }
            result.add(
                FleetSnapshot(
                    factionId = fleet.faction.id,
                    name = fleet.name ?: "Fleet",
                    commander = fleet.commander?.takeIf { !it.isDefault },
                    station = fleet.isStationMode,
                    ships = ships,
                    flags = flags
                )
            )
        }
        current()[location.id] = result
        return result
    }

    fun spawn(snapshot: FleetSnapshot, location: LocationAPI, x: Float, y: Float): CampaignFleetAPI {
        val fleet = Global.getFactory().createEmptyFleet(snapshot.factionId, snapshot.name, true)
        for (ship in snapshot.ships) {
            val variant = ship.variant.clone()
            variant.source = VariantSource.REFIT
            val member = Global.getFactory().createFleetMember(FleetMemberType.SHIP, variant)
            ship.shipName?.let { member.shipName = it }
            ship.captain?.let { member.captain = it }
            fleet.fleetData.addFleetMember(member)
            if (ship.flagship) {
                snapshot.commander?.let { member.captain = it }
                fleet.fleetData.setFlagship(member)
            }
        }
        snapshot.commander?.let { fleet.commander = it }
        fleet.name = snapshot.name
        fleet.isStationMode = snapshot.station
        snapshot.flags.forEach { (key, value) -> fleet.memoryWithoutUpdate.set(key, value) }
        location.addEntity(fleet)
        fleet.setLocation(x, y)
        fleet.fleetData.setSyncNeeded()
        fleet.fleetData.syncIfNeeded()
        for (member in fleet.fleetData.membersListCopy) {
            member.status.repairFully()
            member.repairTracker.cr = member.repairTracker.maxCR
        }
        fleet.addAssignment(FleetAssignment.ORBIT_AGGRESSIVE, location.createToken(x, y), 1000000f)
        return fleet
    }
}

class RespawnFleet : BaseCommandWithSuggestion {
    override fun runCommand(args: String, context: CommandContext): CommandResult {
        Common.campaignOnly(context)?.let { return it }
        val location = Common.player().containingLocation
        val query = args.trim()

        if (query.equals("snapshot", true) || Snapshots.get(location) == null) {
            val taken = Snapshots.take(location)
            Console.showMessage("Snapshot of ${location.name}: ${taken.size} fleets. It stays until 'respawnfleet snapshot' is ran or reload the game.")
            if (query.isEmpty() || query.equals("snapshot", true)) {
                list(taken)
                return CommandResult.SUCCESS
            }
        }

        val snapshot = Snapshots.get(location).orEmpty()
        if (query.isEmpty()) {
            list(snapshot)
            return CommandResult.SUCCESS
        }

        val picked = query.toIntOrNull()?.let { snapshot.getOrNull(it - 1) }
            ?: snapshot.firstOrNull { it.name.contains(query, true) }
        if (picked == null) {
            Console.showMessage("No fleet in the snapshot matches '$query'.")
            list(snapshot)
            return CommandResult.ERROR
        }

        val player = Common.player()
        val fleet = try {
            Snapshots.spawn(picked, location, player.location.x + 400f, player.location.y + 400f)
        } catch (ex: Exception) {
            Console.showException("Respawning ${picked.name} failed:", ex)
            return CommandResult.ERROR
        }
        Console.showMessage("Respawned ${fleet.name} next to player fleet with ${fleet.fleetData.membersListCopy.size} ships.")
        return CommandResult.SUCCESS
    }

    private fun list(snapshot: List<FleetSnapshot>) {
        if (snapshot.isEmpty()) {
            Console.showMessage("No fleets in this snapshot.")
            return
        }
        snapshot.forEachIndexed { i, it -> Console.showMessage("  ${i + 1}  ${it.describe()}") }
        Console.showMessage("Use 'respawnfleet <number>' to respawn one.")
    }

    override fun getSuggestions(parameter: Int, previous: List<String>, context: CommandContext): List<String> {
        if (parameter != 0 || !context.isInCampaign) return emptyList()
        val snapshot = Snapshots.get(Common.player().containingLocation) ?: return listOf("snapshot")
        return snapshot.indices.map { (it + 1).toString() } + "snapshot"
    }
}