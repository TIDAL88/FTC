package ctc.commands

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent.SkillPickPreference
import com.fs.starfarer.api.plugins.OfficerLevelupPlugin
import org.lazywizard.console.BaseCommand.CommandContext
import org.lazywizard.console.BaseCommand.CommandResult
import org.lazywizard.console.BaseCommandWithSuggestion
import org.lazywizard.console.Console
import java.util.Random

class MakeOfficer : BaseCommandWithSuggestion {
    override fun runCommand(args: String, context: CommandContext): CommandResult {
        Common.campaignOnly(context)?.let { return it }
        val parts = Common.tokens(args)
        if (parts.size < 2) return CommandResult.BAD_SYNTAX
        val personality = Common.findPersonality(parts[0])
        if (personality == null) {
            Console.showMessage("Unknown personality '${parts[0]}'. Use one of: ${Common.PERSONALITIES.joinToString(", ")}")
            return CommandResult.ERROR
        }
        val level = parts[1].toIntOrNull()
        if (level == null || level < 1) {
            Console.showMessage("Level must be a whole number of at least 1.")
            return CommandResult.BAD_SYNTAX
        }

        val skills = LinkedHashMap<String, Boolean>()
        var index = 2
        while (index < parts.size) {
            val token = parts[index]
            if (token == SHIP_MARKER) {
                index++
                break
            }
            if (token.equals("none", true)) {
                index++
                continue
            }
            val parsed = exactSkill(token) ?: break
            skills[parsed.first] = parsed.second
            index++
        }
        val shipQuery = parts.drop(index).joinToString(" ")
        val ship = if (shipQuery.isNotEmpty()) Common.findMember(shipQuery) else null
        if (shipQuery.isNotEmpty() && ship == null) {
            Console.showMessage("'${parts[index]}' isn't a skill id and no ship in your fleet matches '$shipQuery'.")
            return CommandResult.ERROR
        }

        val faction = Global.getSector().playerFaction
        val person = OfficerManagerEvent.createOfficer(faction, 1, SkillPickPreference.ANY, false, null, true, false, 0, Random())
        for (skill in person.stats.skillsCopy) {
            if (skill.level > 0f && !skill.skill.isAptitudeEffect) person.stats.setSkillLevel(skill.skill.id, 0f)
        }
        val plugin = Global.getSettings().getPlugin("officerLevelUp") as OfficerLevelupPlugin
        person.stats.level = level
        person.stats.xp = plugin.getXPForLevel(level)
        person.setPersonality(personality)
        for ((id, elite) in skills) person.stats.setSkillLevel(id, if (elite) 2f else 1f)

        val data = Common.player().fleetData
        data.addOfficer(person)
        if (ship != null) {
            ship.captain?.takeIf { !it.isDefault && it !== Global.getSector().playerPerson }?.let { Console.showMessage("${it.name.fullName} was unassigned from ${ship.shipName}.") }
            if (ship.captain === Global.getSector().playerPerson) {
                Console.showMessage("${ship.shipName} is your flagship, the officer was left unassigned.")
            } else {
                ship.captain = person
            }
        }
        data.setSyncNeeded()
        data.syncIfNeeded()

        val max = plugin.getMaxLevel(person)
        if (level > max) Console.showMessage("Note: level $level is above the normal officer cap of $max.")
        Console.showMessage("Created ${Common.describe(person)}.")
        Console.showMessage("Skills: ${Common.skillSummary(person)}")
        return CommandResult.SUCCESS
    }

    private fun exactSkill(token: String): Pair<String, Boolean>? {
        val elite = token.endsWith("+")
        val base = token.removeSuffix("+")
        val settings = Global.getSettings()
        val id = Common.officerSkillIds().firstOrNull { it.equals(base, true) }
            ?: Common.officerSkillIds().firstOrNull { settings.getSkillSpec(it)?.name?.replace(' ', '_').equals(base, true) }
            ?: return null
        return id to elite
    }

    override fun getSuggestions(parameter: Int, previous: List<String>, context: CommandContext): List<String> {
        if (parameter == 0) return Common.PERSONALITIES
        if (parameter == 1) return (1..10).map { it.toString() }
        val ships = Common.player().fleetData.membersListCopy.filter { !it.isFighterWing }.map { it.shipName }
        val afterLevel = previous.drop(2)
        val inShipName = afterLevel.any { it == SHIP_MARKER || (!it.equals("none", true) && exactSkill(it) == null) }
        if (inShipName) return ships
        val taken = afterLevel.mapNotNull { exactSkill(it)?.first }.toSet()
        val skills = Common.officerSkillIds().filter { it !in taken }.flatMap { listOf(it, "$it+") }
        return skills + SHIP_MARKER + ships
    }

    companion object {
        const val SHIP_MARKER = "-"
    }
}

class OfficerSkill : BaseCommandWithSuggestion {
    override fun runCommand(args: String, context: CommandContext): CommandResult {
        Common.campaignOnly(context)?.let { return it }
        val parts = Common.tokens(args)
        if (parts.isNotEmpty() && parts[0].equals("show", true)) {
            val query = parts.drop(1).joinToString(" ")
            val targets: List<PersonAPI> = if (query.isEmpty()) Common.fleetOfficers() else listOfNotNull(Common.findOfficer(query))
            if (targets.isEmpty()) {
                Console.showMessage("No officer matches '$query'.")
                return CommandResult.ERROR
            }
            targets.forEach { Console.showMessage("${Common.describe(it)}: ${Common.skillSummary(it)}") }
            return CommandResult.SUCCESS
        }
        if (parts.size < 3) return CommandResult.BAD_SYNTAX
        val add = when (parts[0].lowercase()) {
            "add" -> true
            "remove", "rem", "del" -> false
            else -> return CommandResult.BAD_SYNTAX
        }
        val parsed = Common.parseSkill(parts[1])
        if (parsed == null) {
            Console.showMessage("Unknown skill '${parts[1]}'.")
            return CommandResult.ERROR
        }
        val query = parts.drop(2).joinToString(" ")
        val person = Common.findOfficer(query)
        if (person == null) {
            Console.showMessage("No officer or ship matches '$query'.")
            return CommandResult.ERROR
        }
        val (id, elite) = parsed
        if (add) {
            person.stats.setSkillLevel(id, if (elite) 2f else 1f)
            Console.showMessage("Gave ${Common.skillName(id)}${if (elite) " (elite)" else ""} to ${person.name.fullName}.")
        } else {
            if (person.stats.getSkillLevel(id) <= 0f) {
                Console.showMessage("${person.name.fullName} doesn't have ${Common.skillName(id)}.")
                return CommandResult.ERROR
            }
            person.stats.setSkillLevel(id, 0f)
            Console.showMessage("Removed ${Common.skillName(id)} from ${person.name.fullName}.")
        }
        person.stats.refreshCharacterStatsEffects()
        Common.player().fleetData.setSyncNeeded()
        Common.player().fleetData.syncIfNeeded()
        Console.showMessage("Skills now: ${Common.skillSummary(person)}")
        return CommandResult.SUCCESS
    }

    override fun getSuggestions(parameter: Int, previous: List<String>, context: CommandContext): List<String> = when (parameter) {
        0 -> listOf("add", "remove", "show")
        1 -> if (previous.firstOrNull() == "show") Common.fleetOfficers().map { it.name.fullName } else Common.officerSkillIds().flatMap { listOf(it, "$it+") }
        else -> Common.fleetOfficers().map { it.name.fullName } + Common.player().fleetData.membersListCopy.filter { !it.isFighterWing }.map { it.shipName }
    }
}
