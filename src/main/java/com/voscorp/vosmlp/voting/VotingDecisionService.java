package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.audit.AuditAction;
import com.voscorp.vosmlp.audit.AuditService;
import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import com.voscorp.vosmlp.journal.StudyGroup;
import com.voscorp.vosmlp.messages.LetterCategory;
import com.voscorp.vosmlp.messages.LetterService;
import com.voscorp.vosmlp.notifications.NotificationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

// Согласие кандидатов, дисквалификация, лидер и итоговое решение куратора
@Service
public class VotingDecisionService {
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final VotingRepository votings;
    private final VotingOptionRepository options;
    private final AppUserRepository users;
    private final VotingService votingService;
    private final LetterService letters;
    private final NotificationService notifications;
    private final AuditService audit;
    private final long disqualifyDays;

    public VotingDecisionService(VotingRepository votings, VotingOptionRepository options, AppUserRepository users,
                                 VotingService votingService, LetterService letters,
                                 NotificationService notifications, AuditService audit,
                                 @Value("${vos.voting.disqualify-days:30}") long disqualifyDays) {
        this.votings = votings;
        this.options = options;
        this.users = users;
        this.votingService = votingService;
        this.letters = letters;
        this.notifications = notifications;
        this.audit = audit;
        this.disqualifyDays = disqualifyDays;
    }

    private Voting load(Long id) {
        return id == null ? null : votings.findById(id).orElse(null);
    }

    // решение принимает именно куратор группы
    private boolean isCurator(AppUser u, Voting v) {
        AppUser curator = v.getStudyGroup().getCurator();
        return u.getRole() == UserRole.TEACHER && curator != null && curator.getId().equals(u.getId());
    }

    private List<AppUser> groupAccounts(StudyGroup group) {
        List<AppUser> result = new ArrayList<>();
        for (AppUser u : users.findAll()) {
            StudyGroup g = u.getLinkedStudent() == null ? null : u.getLinkedStudent().getStudyGroup();
            if ((u.getRole() == UserRole.STUDENT || u.getRole() == UserRole.STAROSTA)
                    && g != null && g.getId().equals(group.getId())) {
                result.add(u);
            }
        }
        return result;
    }

    private VotingOption optionOf(Voting v, Long optionId) {
        for (VotingOption o : options.findByVoting(v)) {
            if (o.getId().equals(optionId)) { return o; }
        }
        return null;
    }

    // ---------- согласие ----------

    public String requestConsent(AppUser actor, Long id) {
        Voting v = load(id);
        if (v == null || !votingService.isManager(actor, v)) { return "Голосование не найдено"; }
        if (v.isOpen() || v.getStatus() == VotingStatus.DECIDED) {
            return "Согласие запрашивается после завершения голосования";
        }
        if (!v.getType().isCandidateBased()) { return "В этом голосовании согласие кандидатов не нужно"; }

        String curatorName = v.getCreatedBy().getFullName();
        int asked = 0;
        for (VotingOption o : options.findByVoting(v)) {
            if (o.getConsent() != ConsentStatus.NOT_ASKED) { continue; }
            o.setConsent(ConsentStatus.PENDING);
            options.save(o);
            asked++;
            letters.sendFromSystem(o.getCandidate(), "Хотите стать старостой?",
                    "Куратор " + curatorName + " спрашивает: готовы ли вы стать старостой группы "
                            + v.getStudyGroup().getName() + "? По итогам голосования вас выбрали одним из лучших кандидатов.\n\n"
                            + "Ответьте на странице голосования кнопками «Согласен» или «Отказываюсь». "
                            + "Без вашего согласия вас не назначат.", LetterCategory.INFO, 6);
            notifications.send(o.getCandidate(), "Вас выбрали одним из лучших кандидатов в старосты. "
                    + "Ответьте, хотите ли вы этой роли.", "/votings/" + v.getId());
        }
        if (asked == 0) { return "Вопрос о согласии уже отправлен"; }
        audit.log(actor, AuditAction.CONSENT_REQUESTED, v.getType().getLabel() + " · " + v.getStudyGroup().getName(),
                null, "кандидатов: " + asked, null);
        return null;
    }

    public String answerConsent(AppUser user, Long id, boolean agree) {
        Voting v = load(id);
        if (v == null || v.isOpen() || v.getStatus() == VotingStatus.DECIDED) { return "Сейчас ответить нельзя"; }
        VotingOption mine = null;
        for (VotingOption o : options.findByVoting(v)) {
            if (o.getCandidate().getId().equals(user.getId())) { mine = o; }
        }
        if (mine == null || mine.getConsent() != ConsentStatus.PENDING) { return "От вас сейчас не ждут ответа"; }

        mine.setConsent(agree ? ConsentStatus.AGREED : ConsentStatus.DECLINED);
        options.save(mine);
        String answer = agree ? "согласился" : "отказался";
        notifications.send(v.getCreatedBy(), user.getFullName() + " " + answer + " стать старостой группы "
                + v.getStudyGroup().getName() + ".", "/votings/" + v.getId());
        audit.log(user, AuditAction.CONSENT_ANSWERED, v.getType().getLabel() + " · " + v.getStudyGroup().getName(),
                "ждали ответа", agree ? "согласен" : "отказался", null);
        return null;
    }

    // ---------- убрать и дисквалифицировать ----------

    public String removeOption(AppUser actor, Long id, Long optionId) {
        Voting v = load(id);
        if (v == null || !votingService.isManager(actor, v)) { return "Голосование не найдено"; }
        if (v.getStatus() == VotingStatus.DECIDED) { return "Решение уже принято"; }
        VotingOption o = optionOf(v, optionId);
        if (o == null || o.getConsent() == ConsentStatus.REMOVED) { return "Кандидат не найден"; }
        o.setConsent(ConsentStatus.REMOVED);
        options.save(o);
        audit.log(actor, AuditAction.CANDIDATE_REMOVED, o.getCandidate().getFullName() + " · " + v.getStudyGroup().getName(),
                null, "убран из голосования", null);
        return null;
    }

    public String disqualify(AppUser actor, Long id, Long optionId, String reason) {
        Voting v = load(id);
        if (v == null || !votingService.isManager(actor, v)) { return "Голосование не найдено"; }
        if (v.getStatus() == VotingStatus.DECIDED) { return "Решение уже принято"; }
        if (!v.getType().isCandidateBased()) { return "В этом голосовании нет кандидатов"; }
        VotingOption o = optionOf(v, optionId);
        if (o == null) { return "Кандидат не найден"; }
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) { return "Укажите причину дисквалификации"; }
        if (text.length() > 300) { return "Причина слишком длинная (до 300 символов)"; }

        AppUser candidate = o.getCandidate();
        LocalDateTime until = LocalDateTime.now().plusDays(disqualifyDays);
        candidate.setCandidacyBannedUntil(until);
        users.save(candidate);
        o.setConsent(ConsentStatus.REMOVED);
        options.save(o);

        notifications.send(candidate, "Вы дисквалифицированы как кандидат: " + text + ". До " + until.format(DT)
                + " вы не можете стать старостой.", "/votings/" + v.getId());
        audit.log(actor, AuditAction.CANDIDATE_DISQUALIFIED,
                candidate.getFullName() + " · " + v.getStudyGroup().getName(), null,
                "дисквалифицирован до " + until.format(DT), text);
        return null;
    }

    // ---------- лидер и решение ----------

    // лидер: среди согласившихся лучшая доля «за» (результаты уже отсортированы)
    @SuppressWarnings("unchecked")
    private VotingOption leaderOption(Voting v, AppUser viewer) {
        Map<String, Object> d = votingService.detail(v, viewer);
        List<Map<String, Object>> results = (List<Map<String, Object>>) d.get("results");
        if (results == null) { return null; }
        Map<String, VotingOption> byName = new HashMap<>();
        for (VotingOption o : options.findByVoting(v)) { byName.put(o.getCandidate().getFullName(), o); }
        for (Map<String, Object> r : results) {
            VotingOption o = byName.get((String) r.get("name"));
            if (o != null && o.getConsent() == ConsentStatus.AGREED && (int) r.get("decisive") > 0) { return o; }
        }
        return null;
    }

    // Проверка перед подписью: текст ошибки или null
    public String validateDecision(AppUser curator, Long id) {
        Voting v = load(id);
        if (v == null || !isCurator(curator, v)) { return "Решение принимает куратор группы"; }
        if (v.isOpen() || v.getStatus() == VotingStatus.DECIDED) { return "Голосование не ждёт решения"; }
        if (v.getType().isCandidateBased()) {
            boolean asked = false;
            boolean pending = false;
            for (VotingOption o : options.findByVoting(v)) {
                if (o.getConsent() == ConsentStatus.PENDING) { pending = true; }
                if (o.getConsent() != ConsentStatus.NOT_ASKED && o.getConsent() != ConsentStatus.REMOVED) { asked = true; }
            }
            if (!asked) { return "Сначала отправьте кандидатам вопрос о согласии"; }
            if (pending) { return "Ждём ответа кандидатов"; }
            if (leaderOption(v, curator) == null) { return "Нет согласившихся кандидатов с голосами. Проведите новое голосование."; }
        }
        return null;
    }

    public String decisionSummary(AppUser curator, Long id) {
        Voting v = load(id);
        if (v == null) { return ""; }
        String group = v.getStudyGroup().getName();
        if (v.getType().isCandidateBased()) {
            VotingOption leader = leaderOption(v, curator);
            return "Назначение старосты группы " + group + ": " + (leader == null ? "" : leader.getCandidate().getFullName());
        }
        List<VotingOption> opts = options.findByVoting(v);
        return "Снятие старосты группы " + group + ": " + (opts.isEmpty() ? "" : opts.get(0).getCandidate().getFullName());
    }

    // Вызывается после подписи: меняет роли
    public void apply(Long votingId, AppUser signer) {
        Voting v = load(votingId);
        if (v == null || v.isOpen() || v.getStatus() == VotingStatus.DECIDED) { return; }
        StudyGroup group = v.getStudyGroup();
        AppUser special1 = null;
        AppUser special2 = null;
        String text;

        if (v.getType().isCandidateBased()) {
            VotingOption leader = leaderOption(v, signer);
            if (leader == null) { return; }
            AppUser winner = leader.getCandidate();
            for (AppUser u : groupAccounts(group)) {
                if (u.getRole() == UserRole.STAROSTA && !u.getId().equals(winner.getId())) {
                    u.setRole(UserRole.STUDENT);
                    users.save(u);
                    special2 = u;
                    notifications.send(u, "Вы больше не староста группы " + group.getName() + ".", "/votings/" + v.getId());
                }
            }
            winner.setRole(UserRole.STAROSTA);
            users.save(winner);
            special1 = winner;
            text = "Назначен староста: " + winner.getFullName();
            notifications.send(winner, "Вы назначены старостой группы " + group.getName()
                    + ". Новая роль полностью заработает после повторного входа.", "/votings/" + v.getId());
        } else {
            List<VotingOption> opts = options.findByVoting(v);
            if (opts.isEmpty()) { return; }
            AppUser starosta = opts.get(0).getCandidate();
            starosta.setRole(UserRole.STUDENT);
            users.save(starosta);
            special1 = starosta;
            text = "Староста снят с поста: " + starosta.getFullName();
            notifications.send(starosta, "Вы сняты с поста старосты группы " + group.getName() + ".", "/votings/" + v.getId());
            notifications.send(v.getCreatedBy(), "Староста снят с поста. Создайте переголосование, чтобы выбрать нового.", "/votings");
        }

        v.markDecided(text);
        votings.save(v);
        for (AppUser u : groupAccounts(group)) {
            if ((special1 != null && u.getId().equals(special1.getId()))
                    || (special2 != null && u.getId().equals(special2.getId()))) { continue; }
            notifications.send(u, "Решение по голосованию: " + text + " (группа " + group.getName() + ").",
                    "/votings/" + v.getId());
        }
        audit.log(signer, AuditAction.VOTING_DECIDED, v.getType().getLabel() + " · " + group.getName(), null, text,
                "Подписано через VOS Gov");
    }

    // «Оставить на посту» (голосование о снятии): без подписи, роли не меняются
    public String keepStarosta(AppUser curator, Long id) {
        Voting v = load(id);
        if (v == null || !isCurator(curator, v)) { return "Решение принимает куратор группы"; }
        if (v.isOpen() || v.getStatus() == VotingStatus.DECIDED || v.getType().isCandidateBased()) {
            return "Голосование не ждёт решения";
        }
        String text = "Староста оставлен на посту";
        v.markDecided(text);
        votings.save(v);
        for (AppUser u : groupAccounts(v.getStudyGroup())) {
            notifications.send(u, "Решение по голосованию о снятии: староста остаётся на посту.", "/votings/" + v.getId());
        }
        audit.log(curator, AuditAction.VOTING_DECIDED, v.getType().getLabel() + " · " + v.getStudyGroup().getName(),
                null, text, null);
        return null;
    }

    // ---------- данные для страницы ----------

    @SuppressWarnings("unchecked")
    public void enrich(Map<String, Object> m, Voting v, AppUser viewer) {
        boolean candidateBased = v.getType().isCandidateBased();
        boolean decided = v.getStatus() == VotingStatus.DECIDED;
        boolean closed = !v.isOpen();
        boolean manager = votingService.isManager(viewer, v);
        boolean curator = isCurator(viewer, v);

        List<VotingOption> opts = options.findByVoting(v);
        Map<String, VotingOption> byName = new HashMap<>();
        for (VotingOption o : opts) { byName.put(o.getCandidate().getFullName(), o); }

        List<Map<String, Object>> results = (List<Map<String, Object>>) m.get("results");
        Map<String, Map<String, Object>> resByName = new HashMap<>();
        List<String> order = new ArrayList<>();
        if (results != null) {
            for (Map<String, Object> r : results) {
                resByName.put((String) r.get("name"), r);
                order.add((String) r.get("name"));
            }
        } else {
            for (VotingOption o : opts) { order.add(o.getCandidate().getFullName()); }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        boolean anyAsked = false;
        boolean anyNotAsked = false;
        List<String> pending = new ArrayList<>();
        String leaderName = "";
        int leaderPercent = 0;
        VotingOption myOption = null;

        for (String name : order) {
            VotingOption o = byName.get(name);
            ConsentStatus c = o.getConsent();
            Map<String, Object> res = resByName.get(name);
            int forPercent = res == null ? 0 : (int) res.get("forPercent");
            int decisive = res == null ? 0 : (int) res.get("decisive");
            boolean me = o.getCandidate().getId().equals(viewer.getId());

            Map<String, Object> r = new LinkedHashMap<>();
            r.put("optionId", o.getId());
            r.put("name", name);
            r.put("consentLabel", c.getLabel());
            r.put("consentClass", c.getCss());
            r.put("removed", c == ConsentStatus.REMOVED);
            r.put("forPercent", forPercent);
            r.put("me", me);
            rows.add(r);

            if (me) { myOption = o; }
            if (c == ConsentStatus.NOT_ASKED) { anyNotAsked = true; }
            else if (c != ConsentStatus.REMOVED) { anyAsked = true; }
            if (c == ConsentStatus.PENDING) { pending.add(name); }
            if (leaderName.isEmpty() && c == ConsentStatus.AGREED && decisive > 0 && closed) {
                leaderName = name;
                leaderPercent = forPercent;
            }
        }

        Map<String, Object> dec = new LinkedHashMap<>();
        dec.put("rows", rows);
        dec.put("candidateBased", candidateBased);
        dec.put("decided", decided);
        dec.put("decisionText", v.getDecision() == null ? "" : v.getDecision());
        dec.put("consentRequested", anyAsked);
        dec.put("leaderName", leaderName);
        dec.put("leaderPercent", leaderPercent);
        dec.put("canRequestConsent", manager && closed && !decided && candidateBased && anyNotAsked);
        dec.put("canModerate", manager && !decided && candidateBased);

        String block = "";
        boolean canDecide = false;
        if (curator && closed && !decided && candidateBased) {
            if (!anyAsked) { block = "Сначала отправьте кандидатам вопрос о согласии."; }
            else if (!pending.isEmpty()) { block = "Ждём ответа: " + String.join(", ", pending) + "."; }
            else if (leaderName.isEmpty()) { block = "Нет согласившихся кандидатов с голосами. Проведите новое голосование."; }
            else { canDecide = true; }
        }
        dec.put("blockReason", block);
        dec.put("canDecide", canDecide);
        dec.put("canDecideRemoval", curator && closed && !decided && !candidateBased);
        dec.put("isCurator", curator);
        dec.put("myPending", closed && !decided && myOption != null && myOption.getConsent() == ConsentStatus.PENDING);
        dec.put("isCandidate", myOption != null);
        dec.put("myConsentLabel", myOption == null ? "" : myOption.getConsent().getLabel());
        m.put("dec", dec);
    }
}