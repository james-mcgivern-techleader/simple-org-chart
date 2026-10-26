package com.jm.simpleorgchart.user;

public class SelfAdminChangeNotAllowedException extends RuntimeException {

	public SelfAdminChangeNotAllowedException() {
		super("Administrators cannot remove their own administrative access or account");
	}
}
