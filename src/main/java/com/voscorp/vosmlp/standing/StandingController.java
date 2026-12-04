package com.voscorp.vosmlp.standing;

import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class StandingController {
    private final StandingService service;
    private final AppUserRepository users;

    public StandingController(StandingService service, AppUserRepository users) {
        this.service = service;
        this.users = users;
    }

    @GetMapping("/standing")
    public String page(Authentication authentication, Model model) {
        AppUser user = users.findByUsername(authentication.getName()).orElseThrow();
        // у админа этой страницы нет: всё на странице «Администрирование»
        if (user.getRole() == UserRole.ADMIN) { return "redirect:/admin"; }
        model.addAllAttributes(service.build(user));
        return "standing/standing";
    }
}