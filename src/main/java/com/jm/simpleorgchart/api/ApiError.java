package com.jm.simpleorgchart.api;

public record ApiError(int status, String code, String message, String path) {

	public ApiError {
		path = ApiErrorPath.sanitize(path);
	}
}
