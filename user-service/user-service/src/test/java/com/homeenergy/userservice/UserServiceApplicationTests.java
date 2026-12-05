package com.homeenergy.userservice;

import com.homeenergy.userservice.entity.User;
import com.homeenergy.userservice.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Disabled
@Slf4j
@SpringBootTest
class UserServiceApplicationTests {

    private static final int NUMBER_OF_USER = 50;

    @Autowired
    public UserRepository userRepository;

    @Test
    void contextLoads() {
    }

    @Test
    void addUserToDB() {
        List<User> users = new ArrayList<>();
        // Short unique tag taaki multiple runs par bhi email hamesha unique rahe
        String uniqueTag = UUID.randomUUID().toString().substring(0, 5);

        for (int i = 1; i <= NUMBER_OF_USER; i++) {
            User user = User.builder()
                    .name("User" + i)
                    .surname("Surname" + i)
                    .email("user" + i + "_" + uniqueTag + "@example.com")
                    .address(i + " Example St")
                    .alerting(i % 2 == 0)
                    .energyAlertingThreshold(1000.0 + (i * 10))
                    .build();

            users.add(user);
        }

        List<User> savedUsers = userRepository.saveAll(users);
        log.info("Successfully inserted {} users. Total users in DB: {}", savedUsers.size(), userRepository.count());
    }
}