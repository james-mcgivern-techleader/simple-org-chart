package com.jm.simpleorgchart.userimport;

sealed interface CompiledAdministratorMapping {

	record Column(int index, String header, Integer sourceColumn) implements CompiledAdministratorMapping {
	}

	record Fixed(boolean value) implements CompiledAdministratorMapping {
	}
}
