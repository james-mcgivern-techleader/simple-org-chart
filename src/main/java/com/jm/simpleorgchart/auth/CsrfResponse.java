package com.jm.simpleorgchart.auth;

public record CsrfResponse(String parameterName, String headerName, String token) {
}
