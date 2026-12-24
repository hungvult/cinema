package com.cinema.account.user;

import java.util.List;

record UserPage(List<UserResponse> items, int page, int size, long totalItems, long totalPages) {}
