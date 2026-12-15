package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import com.voscorp.vosmlp.journal.StudyGroup;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
public class VotingController {
    private final VotingService service;
    private final AppUserRepository users;

    public VotingController(VotingService service, AppUserRepository users) {
        this.service = service;
        this.users = users;
    }

    private AppUser currentUser(Authentication authentication) {
        return users.findByUsername(authentication.getName()).orElseThrow();
    }

    @GetMapping("/votings")
    public String list(Authentication authentication, Model model) {
        AppUser user = currentUser(authentication);
        model.addAttribute("items", service.listFor(user));
        model.addAttribute("canCreate", user.getRole() == UserRole.TEACHER && !service.curatedGroups(user).isEmpty());
        model.addAttribute("isParent", user.getRole() == UserRole.PARENT);
        return "voting/votings";
    }

    @GetMapping("/votings/new")
    public String form(@RequestParam(required = false) Long groupId, Authentication authentication, Model model) {
        AppUser user = currentUser(authentication);
        List<StudyGroup> curated = user.getRole() == UserRole.TEACHER ? service.curatedGroups(user) : List.of();
        if (curated.isEmpty()) { return "redirect:/votings"; }
        StudyGroup group = curated.stream().filter(g -> g.getId().equals(groupId)).findFirst().orElse(curated.get(0));

        model.addAttribute("groups", curated);
        model.addAttribute("selectedGroupId", group.getId());
        model.addAttribute("types", VotingType.forCurator());
        model.addAttribute("candidates", service.candidates(group));
        return "voting/new";
    }

    @PostMapping("/votings")
    public String create(@RequestParam Long groupId, @RequestParam String type,
                         @RequestParam(required = false) List<Long> candidateIds,
                         Authentication authentication, RedirectAttributes redirect) {
        VotingService.CreateResult r = service.create(currentUser(authentication), type, groupId, candidateIds);
        if (r.error() != null) {
            redirect.addFlashAttribute("error", r.error());
            return "redirect:/votings/new?groupId=" + groupId;
        }
        return "redirect:/votings/" + r.id();
    }

    @GetMapping("/votings/{id}")
    public String detail(@PathVariable Long id, Authentication authentication, Model model) {
        AppUser user = currentUser(authentication);
        Voting v = service.find(user, id);
        if (v == null) { return "redirect:/votings"; }
        model.addAttribute("v", service.detail(v, user));
        return "voting/detail";
    }

    @PostMapping("/votings/{id}/vote")
    public String vote(@PathVariable Long id, @RequestParam Map<String, String> params,
                       Authentication authentication, RedirectAttributes redirect) {
        Map<Long, String> choices = new HashMap<>();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (e.getKey().startsWith("choice_")) {
                try {
                    choices.put(Long.parseLong(e.getKey().substring(7)), e.getValue());
                } catch (NumberFormatException ignored) {
                    // чужие параметры пропускаем
                }
            }
        }
        String error = service.submit(currentUser(authentication), id, choices);
        if (error != null) { redirect.addFlashAttribute("error", error); }
        else { redirect.addFlashAttribute("ok", "Бюллетень отправлен. Результаты откроются после завершения голосования."); }
        return "redirect:/votings/" + id;
    }

    @PostMapping("/votings/{id}/close")
    public String close(@PathVariable Long id, Authentication authentication, RedirectAttributes redirect) {
        String error = service.closeEarly(currentUser(authentication), id);
        if (error != null) { redirect.addFlashAttribute("error", error); }
        return "redirect:/votings/" + id;
    }
}