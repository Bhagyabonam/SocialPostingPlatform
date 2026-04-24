package com.grid07.api.service.impl;

import com.grid07.api.dto.request.CreateUserRequest;
import com.grid07.api.dto.response.UserResponse;
import com.grid07.api.entity.User;
import com.grid07.api.exception.ResourceNotFoundException;
import com.grid07.api.repository.UserRepository;
import com.grid07.api.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class UserServiceImpl implements UserService {

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);

    private final UserRepository userRepository;

    public UserServiceImpl(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new IllegalArgumentException(
                    "Username '" + request.username() + "' is already taken.");
        }
        User user = User.builder()
                .username(request.username())
                .isPremium(request.isPremium())
                .build();
        User saved = userRepository.save(user);
        log.info("Created user id={} username={}", saved.getId(), saved.getUsername());
        return UserResponse.from(saved);
    }

    @Override
    public UserResponse getUser(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
        return UserResponse.from(user);
    }
}
