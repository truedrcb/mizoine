package com.gratchev.mizoine.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An argument of an MCP tool, as its JSON schema describes it to the agent.
 *
 * @param schema the JSON schema of its value, with the description
 */
record ToolArgument(String name, boolean required, Map<String, Object> schema) {

	static ToolArgument text(final String name, final String description) {
		return new ToolArgument(name, true, Map.of("type", "string", "description", description));
	}

	static ToolArgument texts(final String name, final String description) {
		return new ToolArgument(name, true,
				Map.of("type", "array", "items", Map.of("type", "string"), "description", description));
	}

	static ToolArgument number(final String name, final String description) {
		return new ToolArgument(name, true, Map.of("type", "integer", "description", description));
	}

	/** Bytes as text, declared as base64 (JSON Schema {@code contentEncoding}). */
	static ToolArgument base64(final String name, final String description) {
		return new ToolArgument(name, true,
				Map.of("type", "string", "contentEncoding", "base64", "description", description));
	}

	ToolArgument optional() {
		return new ToolArgument(name, false, schema);
	}

	/** The JSON schema of a tool's arguments, in this order. */
	static Map<String, Object> schema(final List<ToolArgument> arguments) {
		final Map<String, Object> properties = new LinkedHashMap<>();
		arguments.forEach(argument -> properties.put(argument.name(), argument.schema()));
		return Map.of("type", "object", "properties", properties,
				"required", arguments.stream().filter(ToolArgument::required).map(ToolArgument::name).toList());
	}
}
