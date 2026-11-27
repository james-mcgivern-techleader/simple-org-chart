package com.jm.simpleorgchart.orgchart;

import java.util.List;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(value = "/api/org-chart", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrgChartController {

	private final OrgChartService service;

	public OrgChartController(OrgChartService service) {
		this.service = service;
	}

	@GetMapping
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "getFullOrgChart")
	public List<OrgChartResponse> getOrgChart() {
		return service.getOrgChart().stream().map(OrgChartResponse::from).toList();
	}

	@GetMapping("/default")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "getDefaultOrgChart")
	public List<OrgChartResponse> getDefaultOrgChart() {
		return service.getDefaultOrgChart().stream().map(OrgChartResponse::from).toList();
	}

	@GetMapping("/positions/{positionId}/reports")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "listOrgChartReports")
	public List<OrgChartResponse> findReportsByPositionId(@PathVariable UUID positionId) {
		return service.findReportsByPositionId(positionId).stream().map(OrgChartResponse::from).toList();
	}

	@GetMapping("/focused-position/{positionId}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "getFocusedPositionOrgChart")
	public OrgChartResponse getFocusedPositionOrgChart(@PathVariable UUID positionId) {
		return OrgChartResponse.from(service.getFocusedPositionOrgChart(positionId));
	}

	@GetMapping("/focused-user/{userId}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "getFocusedUserOrgChart")
	public OrgChartResponse getFocusedOrgChart(@PathVariable UUID userId) {
		return OrgChartResponse.from(service.getFocusedOrgChart(userId));
	}

	@GetMapping("/focused-team/{teamId}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "getFocusedTeamOrgChart")
	public List<OrgChartResponse> getFocusedTeamOrgChart(@PathVariable UUID teamId) {
		return service.getFocusedTeamOrgChart(teamId).stream().map(OrgChartResponse::from).toList();
	}
}
