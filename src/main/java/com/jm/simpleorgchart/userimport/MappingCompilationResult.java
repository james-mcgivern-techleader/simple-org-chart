package com.jm.simpleorgchart.userimport;

import java.util.List;

sealed interface MappingCompilationResult permits MappingCompilationResult.Compiled, MappingCompilationResult.Rejected {

	record Compiled(CompiledImportMappings mappings) implements MappingCompilationResult {
	}

	record Rejected(List<UserImportIssue> issues) implements MappingCompilationResult {

		public Rejected {
			issues = List.copyOf(issues);
		}
	}
}
