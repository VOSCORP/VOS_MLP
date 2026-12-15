package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import com.voscorp.vosmlp.journal.StudyGroup;
import com.voscorp.vosmlp.signatures.SignAction;
import com.voscorp.vosmlp.signatures.SignatureService;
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
    private final VotingDecisionService decisions;
    private final SignatureService signatures;
    private final AppUserRepository users;
    private final com.voscorp.vosmlp.decree.DecreeService decrees;

    public VotingController(VotingService service, VotingDecisionService decisions,
                            SignatureService signatures, AppUserRepository users,
                            com.voscorp.vosmlp.decree.DecreeService decrees) {
        this.service = service;
        this.decisions = decisions;
        this.signatures = signatures;
        this.users = users;
        this.decrees = decrees;
    }

    private AppUser currentUser(Authentication authentication) {
        return users.findByUsername(authentication.getName()).orElseThrow();
    }

    private String back(Long id, String error, String okMessage, RedirectAttributes redirect) {
        if (error != null) { redirect.addFlashAttribute("error", error); }
        else if (okMessage != null) { redirect.addFlashAttribute("ok", okMessage); }
        return "redirect:/votings/" + id;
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
        decrees.fulfill(groupId, r.id()); // если был указ администрации, он выполнен
        return "redirect:/votings/" + r.id();
    }

    @GetMapping("/votings/{id}")
    public String detail(@PathVariable Long id, Authentication authentication, Model model) {
        AppUser user = currentUser(authentication);
        Voting v = service.find(user, id);
        if (v == null) { return "redirect:/votings"; }
        Map<String, Object> data = service.detail(v, user);
        decisions.enrich(data, v, user);
        model.addAttribute("v", data);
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
        return back(id, error, "Бюллетень отправлен. Результаты откроются после завершения голосования.", redirect);
    }

    @PostMapping("/votings/{id}/close")
    public String close(@PathVariable Long id, Authentication authentication, RedirectAttributes redirect) {
        return back(id, service.closeEarly(currentUser(authentication), id), null, redirect);
    }

    // ---------- согласие, кандидаты, решение ----------

    @PostMapping("/votings/{id}/consent-request")
    public String consentRequest(@PathVariable Long id, Authentication authentication, RedirectAttributes redirect) {
        return back(id, decisions.requestConsent(currentUser(authentication), id),
                "Кандидатам отправлен вопрос о согласии.", redirect);
    }

    @PostMapping("/votings/{id}/consent")
    public String consent(@PathVariable Long id, @RequestParam String answer,
                          Authentication authentication, RedirectAttributes redirect) {
        String error = decisions.answerConsent(currentUser(authentication), id, "agree".equals(answer));
        return back(id, error, "Ваш ответ сохранён.", redirect);
    }

    @PostMapping("/votings/{id}/options/{optionId}/remove")
    public String remove(@PathVariable Long id, @PathVariable Long optionId,
                         Authentication authentication, RedirectAttributes redirect) {
        return back(id, decisions.removeOption(currentUser(authentication), id, optionId),
                "Кандидат убран из голосования.", redirect);
    }

    @PostMapping("/votings/{id}/options/{optionId}/disqualify")
    public String disqualify(@PathVariable Long id, @PathVariable Long optionId, @RequestParam String reason,
                             Authentication authentication, RedirectAttributes redirect) {
        return back(id, decisions.disqualify(currentUser(authentication), id, optionId, reason),
                "Кандидат дисквалифицирован.", redirect);
    }

    // Итоговое решение куратора: подпись через VOS Gov, роль меняется после подтверждения
    @PostMapping("/votings/{id}/decide")
    public String decide(@PathVariable Long id, Authentication authentication, RedirectAttributes redirect) {
        AppUser user = currentUser(authentication);
        String error = decisions.validateDecision(user, id);
        if (error != null) { return back(id, error, null, redirect); }
        return signatures.require(user, SignAction.VOTING_DECISION, id,
                decisions.decisionSummary(user, id), "/votings/" + id);
    }

    @PostMapping("/votings/{id}/keep")
    public String keep(@PathVariable Long id, Authentication authentication, RedirectAttributes redirect) {
        return back(id, decisions.keepStarosta(currentUser(authentication), id),
                "Староста оставлен на посту.", redirect);
    }
}