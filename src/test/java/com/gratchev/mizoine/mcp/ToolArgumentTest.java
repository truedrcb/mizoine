package com.gratchev.mizoine.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ToolArgumentTest {

	@Test
	void theSchemaDescribesEachArgument() {
		assertThat(ToolArgument.schema(List.of(ToolArgument.text("path", "Where"), ToolArgument.texts("tags", "Which"),
				ToolArgument.number("limit", "How many"), ToolArgument.base64("content", "The bytes"))))
				.isEqualTo(Map.of("type", "object",
						"properties", Map.of(
								"path", Map.of("type", "string", "description", "Where"),
								"tags", Map.of("type", "array", "items", Map.of("type", "string"), "description", "Which"),
								"limit", Map.of("type", "integer", "description", "How many"),
								"content", Map.of("type", "string", "contentEncoding", "base64", "description", "The bytes")),
						"required", List.of("path", "tags", "limit", "content")));
	}

	@Test
	void anOptionalArgumentIsDescribedButNotRequired() {
		final Map<String, Object> schema = ToolArgument.schema(List.of(ToolArgument.text("path", "Where"),
				ToolArgument.text("name", "Optional: its name").optional()));

		assertThat(schema).containsEntry("required", List.of("path"));
		assertThat(schema.get("properties")).asString().contains("Optional: its name");
	}
}
