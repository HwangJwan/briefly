package com.briefly.team;

import com.briefly.auth.AuthProperties;
import com.briefly.user.Role;
import com.briefly.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InvitationService {

    private final InvitationStore invitationStore;
    private final UserRepository userRepository;
    private final AuthProperties properties;

    public InvitationService(InvitationStore invitationStore, UserRepository userRepository,
                             AuthProperties properties) {
        this.invitationStore = invitationStore;
        this.userRepository = userRepository;
        this.properties = properties;
    }

    public String invite(long teamId, String email, Role role) {
        if (role == Role.OWNER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot invite as OWNER");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        return invitationStore.create(teamId, email, role, properties.invitationTtl());
    }
}
