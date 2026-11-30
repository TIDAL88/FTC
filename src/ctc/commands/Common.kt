package ctc.commands

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.campaign.FleetAssignment
import com.fs.starfarer.api.campaign.SectorEntityToken
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.impl.campaign.ids.Personalities
import org.lazywizard.console.BaseCommand.CommandContext
import org.lazywizard.console.BaseCommand.CommandResult
import org.lazywizard.console.CommonStrings
import org.lazywizard.console.Console

object Common {

    val PERSONALITIES = listOf(
        Personalities.TIMID,
        Personalities.CAUTIOUS,
        Personalities.STEADY,
        Personalities.AGGRESSIVE,
        Personalities.RECKLESS
    )

    fun player(): CampaignFleetAPI = Global.getSector().playerFleet

    fun campaignOnly(context: CommandContext): CommandResult? {
        if (context.isInCampaign) return null
        Console.showMessage(CommonStrings.ERROR_CAMPAIGN_ONLY)
        return CommandResult.WRONG_CONTEXT
    }

    fun tokens(args: String): List<String> = args.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    fun findPersonality(input: String): String? =
        PERSONALITIES.firstOrNull { it.equals(input, true) } ?: PERSONALITIES.firstOrNull { it.startsWith(input.lowercase()) }

    fun officerSkillIds(): List<String> = Global.getSettings().skillIds.filter {
        val spec = Global.getSettings().getSkillSpec(it)
        spec != null && spec.isCombatOfficerSkill
    }

    fun findSkill(input: String): String? {
        val ids = Global.getSettings().skillIds
        ids.firstOrNull { it.equals(input, true) }?.let { return it }
        val normalized = input.replace('_', ' ')
        ids.firstOrNull { Global.getSettings().getSkillSpec(it)?.name.equals(normalized, true) }?.let { return it }
        val officer = officerSkillIds()
        return officer.firstOrNull { it.contains(input, true) }
            ?: officer.firstOrNull { Global.getSettings().getSkillSpec(it)?.name?.contains(normalized, true) == true }
    }

    fun parseSkill(raw: String): Pair<String, Boolean>? {
        val elite = raw.endsWith("+") || raw.endsWith(":elite", true)
        val base = raw.removeSuffix("+").let { if (it.endsWith(":elite", true)) it.dropLast(6) else it }
        val id = findSkill(base) ?: return null
        return id to elite
    }

    fun skillName(id: String): String = Global.getSettings().getSkillSpec(id)?.name ?: id

    fun fleetOfficers(): List<PersonAPI> {
        val fleet = player()
        val people = LinkedHashSet<PersonAPI>()
        people.add(Global.getSector().playerPerson)
        fleet.fleetData.officersCopy.forEach { people.add(it.person) }
        fleet.fleetData.membersListCopy.forEach { member ->
            val captain = member.captain
            if (captain != null && !captain.isDefault) people.add(captain)
        }
        return people.toList()
    }

    fun findOfficer(query: String): PersonAPI? {
        val q = query.trim()
        if (q.equals("player", true) || q.equals("me", true)) return Global.getSector().playerPerson
        val people = fleetOfficers()
        val members = player().fleetData.membersListCopy
        members.firstOrNull { it.shipName.equals(q, true) }?.captain?.takeIf { !it.isDefault }?.let { return it }
        people.firstOrNull { it.name.fullName.equals(q, true) }?.let { return it }
        people.firstOrNull { it.name.first.equals(q, true) || it.name.last.equals(q, true) }?.let { return it }
        members.firstOrNull { it.shipName.contains(q, true) }?.captain?.takeIf { !it.isDefault }?.let { return it }
        return people.firstOrNull { it.name.fullName.contains(q, true) }
    }

    fun findMember(query: String): FleetMemberAPI? {
        val members = player().fleetData.membersListCopy.filter { !it.isFighterWing }
        return members.firstOrNull { it.shipName.equals(query, true) }
            ?: members.firstOrNull { it.shipName.contains(query, true) }
            ?: members.firstOrNull { it.hullSpec.hullName.equals(query, true) && (it.captain == null || it.captain.isDefault) }
            ?: members.firstOrNull { it.hullSpec.hullName.equals(query, true) }
    }

    fun shipOf(person: PersonAPI): FleetMemberAPI? = player().fleetData.membersListCopy.firstOrNull { it.captain === person }

    fun describe(person: PersonAPI): String {
        val ship = shipOf(person)?.let { " on ${it.shipName}" } ?: ""
        return "${person.name.fullName} (level ${person.stats.level}, ${person.personalityAPI.displayName})$ship"
    }

    fun skillSummary(person: PersonAPI): String =
        person.stats.skillsCopy
            .filter { it.level > 0f && !it.skill.isAptitudeEffect }
            .joinToString(", ") { skillName(it.skill.id) + if (it.level >= 2f) " (elite)" else "" }
            .ifEmpty { "none" }

    fun teleportTo(target: SectorEntityToken) {
        val playerFleet = player()
        val destination = target.containingLocation
        val offsetX = target.location.x + 250f
        val offsetY = target.location.y + 250f
        if (playerFleet.containingLocation !== destination) {
            playerFleet.containingLocation.removeEntity(playerFleet)
            destination.addEntity(playerFleet)
            Global.getSector().currentLocation = destination
        }
        playerFleet.setLocation(offsetX, offsetY)
        playerFleet.setNoEngaging(2f)
        playerFleet.clearAssignments()
        playerFleet.addAssignment(FleetAssignment.GO_TO_LOCATION, target, 1f)
    }

    fun locationName(token: SectorEntityToken): String = token.containingLocation?.name ?: "unknown location"
}
