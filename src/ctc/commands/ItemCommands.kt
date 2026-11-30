package ctc.commands

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.SpecialItemData
import org.lazywizard.console.BaseCommand.CommandContext
import org.lazywizard.console.BaseCommand.CommandResult
import org.lazywizard.console.BaseCommandWithSuggestion
import org.lazywizard.console.Console

class AddSpecials : BaseCommandWithSuggestion {
    override fun runCommand(args: String, context: CommandContext): CommandResult {
        Common.campaignOnly(context)?.let { return it }
        val parts = Common.tokens(args)
        if (parts.isEmpty()) return CommandResult.BAD_SYNTAX
        val specs = Global.getSettings().allSpecialItemSpecs
        val query = parts[0]
        val spec = specs.firstOrNull { it.id.equals(query, true) }
            ?: specs.firstOrNull { it.name.replace(' ', '_').equals(query, true) }
            ?: specs.firstOrNull { it.id.contains(query, true) }
            ?: specs.firstOrNull { it.name.replace(' ', '_').contains(query, true) }
        if (spec == null) {
            Console.showMessage("No special item matches '$query'. Use 'list specials' for ids.")
            return CommandResult.ERROR
        }
        val count = if (parts.size > 1) parts[1].toIntOrNull() else 1
        if (count == null || count < 1) {
            Console.showMessage("Amount must be a positive whole number.")
            return CommandResult.BAD_SYNTAX
        }
        val data = if (parts.size > 2) parts.drop(2).joinToString(" ") else null
        try {
            Common.player().cargo.addSpecial(SpecialItemData(spec.id, data), count.toFloat())
        } catch (ex: Exception) {
            Console.showMessage("Couldn't add ${spec.id}${data?.let { " with data '$it'" } ?: ""}: ${ex.message}")
            return CommandResult.ERROR
        }
        Console.showMessage("Added $count x ${spec.name} (${spec.id}) to cargo.")
        return CommandResult.SUCCESS
    }

    override fun getSuggestions(parameter: Int, previous: List<String>, context: CommandContext): List<String> = when (parameter) {
        0 -> Global.getSettings().allSpecialItemSpecs.map { it.id }
        1 -> listOf("1", "2", "3", "6", "10")
        else -> emptyList()
    }
}

