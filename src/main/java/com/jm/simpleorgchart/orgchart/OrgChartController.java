package com.jm.simpleorgchart.orgchart;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value = "/api/org-chart", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrgChartController {

	private final OrgChartService service;

	public OrgChartController(OrgChartService service) {
		this.service = service;
	}

	@GetMapping
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	public List<OrgChartResponse> getOrgChart() {
		return service.getOrgChart().stream().map(OrgChartResponse::from).toList();
	}
}
