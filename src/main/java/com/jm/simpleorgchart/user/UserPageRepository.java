package com.jm.simpleorgchart.user;

public interface UserPageRepository {

	UserListPage findPage(UserListQuery query);
}
