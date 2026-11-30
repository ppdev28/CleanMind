package com.example.cleannotes.ai.tools

import com.example.cleannotes.ai.domain.AISettings
import com.example.cleannotes.ai.domain.AIToolCall
import com.example.cleannotes.ai.domain.AIToolSpec
import javax.inject.Inject

/** The complete list of things a model can ask for. Anything else is refused. */
class ToolRegistry @Inject constructor() {
	private val tools =
		(NoteTools.all + ContentTools.all + TaskTools.all + OrganizationTools.all)
			.associateBy { it.name }

	fun declarations(settings: AISettings): List<AIToolSpec> =
		tools.values
			.filter { it.allowed(settings) }
			.map { AIToolSpec(it.name, it.description, it.parameters) }

	/** Never throws for a bad call: the model receives the reason and may correct itself. */
	fun execute(call: AIToolCall, workspace: Workspace): ToolOutcome {
		val tool = tools[call.name] ?: return ToolOutcome.Failure("La herramienta no existe.")
		if (!tool.allowed(workspace.settings))
			return ToolOutcome.Failure("El usuario no ha concedido permiso para esta herramienta.")
		JsonSchema.validate(tool.parameters, call.arguments)?.let {
			return ToolOutcome.Failure(it)
		}
		return try {
			tool.run(workspace, ToolArgs(call.arguments))
		} catch (error: ToolFailure) {
			ToolOutcome.Failure(error.message.orEmpty())
		}
	}
}
