package com.grid07.api.service;

import com.grid07.api.dto.request.CreateUserRequest;
import com.grid07.api.dto.response.UserResponse;

public interface UserService {
    UserResponse createUser(CreateUserRequest request);
    UserResponse getUser(Long id);
}
