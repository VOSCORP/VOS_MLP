package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.attendance.AttendanceCalc;
import com.voscorp.vosmlp.audit.AuditAction;
import com.voscorp.vosmlp.audit.AuditService;
import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import com.voscorp.vosmlp.journal.JournalCalc;
import com.voscorp.vosmlp.journal.StudyGroup;
import com.voscorp.vosmlp.journal.StudyGroupRepository;
import com.voscorp.vosmlp.notifications.NotificationService;
import com.voscorp.vosmlp.students.Student;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class VotingService {
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    public record CreateResult(Long id, String error) {}

    private final VotingRepository votings;
    private final VotingOptionRepository options;
    private final VotingBallotRepository ballots;
    private final VoteChoiceRepository choices;
    private final StudyGroupRepository groups;
    private final AppUserRepository users;
    private final JournalCalc journalCalc;
    private final AttendanceCalc attendanceCalc;
    private final NotificationService notifications;
    private final AuditService audit;
    private final long durationMinutes;

    public VotingService(VotingRepository votings, VotingOptionRepository options, VotingBallotRepository ballots,
                         VoteChoiceRepository choices, StudyGroupRepository groups, AppUserRepository users,
                         JournalCalc journalCalc, AttendanceCalc attendanceCalc, NotificationService notifications,
                         AuditService audit, @Value("${vos.voting.duration-minutes:4320}") long durationMinutes) {
        this.votings = votings;
        this.options = options;
        this.ballots = ballots;
        this.choices = choices;
        this.groups = groups;
        this.users = users;
        this.journalCalc = journalCalc;
        this.attendanceCalc = attendanceCalc;
        this.notifications = notifications;
        this.audit = audit;
        this.durationMinutes = durationMinutes;
    }

    // ---------- вспомогательное ----------

    private StudyGroup groupOf(AppUser u) {
        return u.getLinkedStudent() == null ? null : u.getLinkedStudent().getStudyGroup();
    }

    // аккаунты студентов группы (студенты и староста)
    private List<AppUser> groupAccounts(StudyGroup group) {
        List<AppUser> result = new ArrayList<>();
        for (AppUser u : users.findAll()) {
            StudyGroup g = groupOf(u);
            if ((u.getRole() == UserRole.STUDENT || u.getRole() == UserRole.STAROSTA)
                    && g != null && g.getId().equals(group.getId())) {
                result.add(u);
            }
        }
        result.sort(Comparator.comparing(AppUser::getFullName));
        return result;
    }

    private AppUser starostaOf(StudyGroup group) {
        for (AppUser u : groupAccounts(group)) {
            if (u.getRole() == UserRole.STAROSTA) { return u; }
        }
        return null;
    }

    public List<StudyGroup> curatedGroups(AppUser teacher) {
        return groups.findByCurator(teacher);
    }

    public boolean isManager(AppUser u, Voting v) {
        if (u.getRole() == UserRole.ADMIN) { return true; }
        AppUser curator = v.getStudyGroup().getCurator();
        return curator != null && curator.getId().equals(u.getId());
    }

    // кто голосует: студенты группы, кроме кандидатов и тех, кому временно нельзя
    public List<AppUser> votersOf(Voting v) {
        Set<Long> candidates = new HashSet<>();
        for (VotingOption o : options.findByVoting(v)) { candidates.add(o.getCandidate().getId()); }
        List<AppUser> result = new ArrayList<>();
        for (AppUser u : groupAccounts(v.getStudyGroup())) {
            if (!candidates.contains(u.getId()) && !u.isVotingBanned()) { result.add(u); }
        }
        return result;
    }

    // ---------- кандидаты ----------

    // Все студенты группы с проверкой условий: нужны ВСЕ (стипендия, посещаемость от 90%, нет блокировок)
    public Map<String, List<Map<String, Object>>> candidates(StudyGroup group) {
        List<Map<String, Object>> eligible = new ArrayList<>();
        List<Map<String, Object>> others = new ArrayList<>();
        for (AppUser u : groupAccounts(group)) {
            Student s = u.getLinkedStudent();
            boolean scholarship = "YES".equals(journalCalc.scholarship(s).getStatus());
            int attendance = attendanceCalc.percentOverall(s);
            List<String> reasons = new ArrayList<>();
            if (!scholarship) { reasons.add("нет повышенной стипендии (синей галочки)"); }
            if (attendance < 90) { reasons.add("посещаемость " + attendance + "% (нужно от 90%)"); }
            if (u.isVotingBanned()) { reasons.add("не участвует в голосованиях до " + u.getVotingBannedUntil().format(DT)); }
            else if (u.isCandidacyBanned()) { reasons.add("дисквалифицирован до " + u.getCandidacyBannedUntil().format(DT)); }

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("name", u.getFullName());
            m.put("attendance", attendance);
            m.put("scholarship", scholarship);
            m.put("reasonText", String.join("; ", reasons));
            (reasons.isEmpty() ? eligible : others).add(m);
        }
        Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
        result.put("eligible", eligible);
        result.put("others", others);
        return result;
    }

    // ---------- создание ----------

    public CreateResult create(AppUser curator, String typeRaw, Long groupId, List<Long> candidateIds) {
        VotingType type;
        try {
            type = VotingType.valueOf(typeRaw);
        } catch (Exception e) {
            return new CreateResult(null, "Выберите тип голосования");
        }
        StudyGroup group = groupId == null ? null : groups.findById(groupId).orElse(null);
        if (curator.getRole() != UserRole.TEACHER || group == null || group.getCurator() == null
                || !group.getCurator().getId().equals(curator.getId())) {
            return new CreateResult(null, "Голосования создаёт куратор группы");
        }
        if (votings.existsByStudyGroupAndStatus(group, VotingStatus.OPEN)) {
            return new CreateResult(null, "В группе уже идёт голосование. Дождитесь его завершения.");
        }

        List<AppUser> picked = new ArrayList<>();
        if (type.isCandidateBased()) {
            Set<Long> ids = candidateIds == null ? Set.of() : new LinkedHashSet<>(candidateIds);
            if (ids.isEmpty()) { return new CreateResult(null, "Выберите хотя бы одного кандидата"); }
            if (ids.size() > 3) { return new CreateResult(null, "Можно выбрать не больше трёх кандидатов"); }
            Set<Long> allowed = new HashSet<>();
            for (Map<String, Object> m : candidates(group).get("eligible")) { allowed.add((Long) m.get("id")); }
            for (Long id : ids) {
                AppUser u = allowed.contains(id) ? users.findById(id).orElse(null) : null;
                if (u == null) { return new CreateResult(null, "Один из выбранных студентов не подходит по условиям"); }
                picked.add(u);
            }
        } else {
            AppUser starosta = starostaOf(group);
            if (starosta == null) { return new CreateResult(null, "В группе сейчас нет старосты"); }
            picked.add(starosta);
        }

        Voting v = votings.save(new Voting(type, group, curator, LocalDateTime.now().plusMinutes(durationMinutes)));
        for (AppUser c : picked) { options.save(new VotingOption(v, c)); }

        for (AppUser voter : votersOf(v)) {
            notifications.send(voter, "Открыто голосование: " + type.getLabel() + " (" + group.getName()
                    + "). Срок до " + v.getClosesAt().format(DT) + ".", "/votings/" + v.getId());
        }
        audit.log(curator, AuditAction.VOTING_CREATED, type.getLabel() + " · " + group.getName(), null,
                "кандидатов: " + picked.size(), "Срок до " + v.getClosesAt().format(DT));
        return new CreateResult(v.getId(), null);
    }

    // ---------- бюллетень ----------

    // choicesByOption: номер пункта, значение FOR, AGAINST или всё остальное (воздержался)
    public String submit(AppUser voter, Long votingId, Map<Long, String> choicesByOption) {
        Voting v = votingId == null ? null : votings.findById(votingId).orElse(null);
        if (v == null) { return "Голосование не найдено"; }
        if (!v.isOpen() || v.getClosesAt().isBefore(LocalDateTime.now())) { return "Голосование уже завершено"; }
        if (votersOf(v).stream().noneMatch(u -> u.getId().equals(voter.getId()))) {
            return "Вы не участвуете в этом голосовании";
        }
        if (ballots.existsByVotingAndVoter(v, voter)) { return "Вы уже проголосовали, изменить выбор нельзя"; }

        VotingBallot ballot = ballots.save(new VotingBallot(v, voter));
        for (VotingOption o : options.findByVoting(v)) {
            String value = choicesByOption.get(o.getId());
            if ("FOR".equals(value)) { choices.save(new VoteChoice(ballot, o, VoteValue.FOR)); }
            else if ("AGAINST".equals(value)) { choices.save(new VoteChoice(ballot, o, VoteValue.AGAINST)); }
        }
        // содержимое бюллетеня в аудит не пишем (тайна голосования)
        audit.log(voter, AuditAction.BALLOT_SUBMITTED, "Голосование №" + v.getId() + " · " + v.getType().getLabel(),
                null, "бюллетень отправлен", null);
        return null;
    }

    // ---------- закрытие ----------

    private void close(Voting v, AppUser actor) {
        v.close();
        votings.save(v);
        String text = "Голосование завершено: " + v.getType().getLabel() + " (" + v.getStudyGroup().getName()
                + "). Результаты доступны.";
        for (AppUser voter : votersOf(v)) { notifications.send(voter, text, "/votings/" + v.getId()); }
        if (v.getCreatedBy() != null) { notifications.send(v.getCreatedBy(), text, "/votings/" + v.getId()); }
        String target = v.getType().getLabel() + " · " + v.getStudyGroup().getName();
        if (actor == null) { audit.system(AuditAction.VOTING_CLOSED, target, "Закрыто по истечении срока"); }
        else { audit.log(actor, AuditAction.VOTING_CLOSED, target, null, "завершено", "Закрыто досрочно"); }
    }

    // Досрочно можно закрыть, когда бюллетень отправили все допущенные
    public String closeEarly(AppUser actor, Long id) {
        Voting v = id == null ? null : votings.findById(id).orElse(null);
        if (v == null || !isManager(actor, v)) { return "Голосование не найдено"; }
        if (!v.isOpen()) { return "Голосование уже завершено"; }
        int total = votersOf(v).size();
        int submitted = ballots.findByVoting(v).size();
        if (submitted < total) { return "Ещё не все проголосовали: осталось " + (total - submitted); }
        close(v, actor);
        return null;
    }

    // по истечении срока голосование закрывается само
    @Scheduled(initialDelay = 45_000, fixedDelay = 60_000)
    public void closeExpired() {
        for (Voting v : votings.findByStatus(VotingStatus.OPEN)) {
            if (v.getClosesAt().isBefore(LocalDateTime.now())) { close(v, null); }
        }
    }

    // ---------- списки и страница ----------

    // сколько открытых голосований ждут вашего бюллетеня (число в меню)
    public long pendingFor(AppUser viewer) {
        if (viewer.getRole() != UserRole.STUDENT && viewer.getRole() != UserRole.STAROSTA) { return 0; }
        StudyGroup g = groupOf(viewer);
        if (g == null) { return 0; }
        long count = 0;
        for (Voting v : votings.findByStudyGroupOrderByCreatedAtDesc(g)) {
            if (v.isOpen() && v.getClosesAt().isAfter(LocalDateTime.now())
                    && votersOf(v).stream().anyMatch(u -> u.getId().equals(viewer.getId()))
                    && !ballots.existsByVotingAndVoter(v, viewer)) {
                count++;
            }
        }
        return count;
    }

    public List<Map<String, Object>> listFor(AppUser viewer) {
        List<Voting> list = new ArrayList<>();
        if (viewer.getRole() == UserRole.ADMIN) {
            list = votings.findAllByOrderByCreatedAtDesc();
        } else if (viewer.getRole() == UserRole.TEACHER) {
            list = votings.findByCreatedByOrderByCreatedAtDesc(viewer);
        } else if (viewer.getRole() == UserRole.STUDENT || viewer.getRole() == UserRole.STAROSTA) {
            StudyGroup g = groupOf(viewer);
            if (g != null) { list = votings.findByStudyGroupOrderByCreatedAtDesc(g); }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Voting v : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", v.getId());
            m.put("title", v.getType().getLabel());
            m.put("groupName", v.getStudyGroup().getName());
            m.put("statusLabel", v.getStatus().getLabel());
            m.put("statusClass", v.getStatus().getCss());
            m.put("deadlineText", v.getClosesAt().format(DT));
            String mine = "";
            if (v.isOpen() && (viewer.getRole() == UserRole.STUDENT || viewer.getRole() == UserRole.STAROSTA)) {
                boolean allowed = votersOf(v).stream().anyMatch(u -> u.getId().equals(viewer.getId()));
                if (!allowed) { mine = "Вы не участвуете"; }
                else { mine = ballots.existsByVotingAndVoter(v, viewer) ? "Вы проголосовали" : "Ждёт вашего голоса"; }
            }
            m.put("mine", mine);
            result.add(m);
        }
        return result;
    }

    public Voting find(AppUser viewer, Long id) {
        Voting v = id == null ? null : votings.findById(id).orElse(null);
        if (v == null) { return null; }
        if (isManager(viewer, v)) { return v; }
        StudyGroup g = groupOf(viewer);
        boolean sameGroup = g != null && g.getId().equals(v.getStudyGroup().getId())
                && (viewer.getRole() == UserRole.STUDENT || viewer.getRole() == UserRole.STAROSTA);
        return sameGroup ? v : null;
    }

    // Всё для страницы голосования. Тайна: проценты видят все, числа и имена только куратор и админ, и только после закрытия.
    public Map<String, Object> detail(Voting v, AppUser viewer) {
        boolean manager = isManager(viewer, v);
        boolean removal = !v.getType().isCandidateBased();
        boolean open = v.isOpen() && v.getClosesAt().isAfter(LocalDateTime.now());
        List<VotingOption> opts = options.findByVoting(v);
        List<AppUser> voters = votersOf(v);
        boolean isVoter = voters.stream().anyMatch(u -> u.getId().equals(viewer.getId()));
        boolean voted = ballots.existsByVotingAndVoter(v, viewer);
        int submitted = ballots.findByVoting(v).size();

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", v.getId());
        m.put("typeLabel", v.getType().getLabel());
        m.put("groupName", v.getStudyGroup().getName());
        m.put("statusLabel", v.getStatus().getLabel());
        m.put("statusClass", v.getStatus().getCss());
        m.put("deadlineText", v.getClosesAt().format(DT));
        m.put("createdBy", v.getCreatedBy().getFullName());
        m.put("removal", removal);
        m.put("open", open);
        m.put("closed", !v.isOpen());
        m.put("manager", manager);
        m.put("canVote", open && isVoter && !voted);
        m.put("voted", voted);
        m.put("submitted", submitted);
        m.put("totalVoters", voters.size());
        m.put("canClose", manager && open && submitted >= voters.size());

        String reason = "";
        if (open && !isVoter && !manager) {
            boolean candidate = opts.stream().anyMatch(o -> o.getCandidate().getId().equals(viewer.getId()));
            reason = candidate
                    ? (removal ? "Голосование о вашем снятии: вы в нём не участвуете." : "Вы кандидат в этом голосовании и не голосуете.")
                    : (viewer.isVotingBanned() ? "Вы временно не можете участвовать в голосованиях." : "Вы не участвуете в этом голосовании.");
        }
        m.put("notAllowedReason", reason);

        List<Map<String, Object>> optionViews = new ArrayList<>();
        for (VotingOption o : opts) {
            Map<String, Object> ov = new LinkedHashMap<>();
            ov.put("id", o.getId());
            ov.put("name", o.getCandidate().getFullName());
            optionViews.add(ov);
        }
        m.put("options", optionViews);

        if (!v.isOpen()) {
            // результаты по каждому пункту
            Map<Long, List<String>> forNames = new HashMap<>();
            Map<Long, List<String>> againstNames = new HashMap<>();
            for (VoteChoice c : choices.findByBallotVoting(v)) {
                Long oid = c.getOption().getId();
                String name = c.getBallot().getVoter().getFullName();
                (c.getChoice() == VoteValue.FOR ? forNames : againstNames)
                        .computeIfAbsent(oid, k -> new ArrayList<>()).add(name);
            }
            List<Map<String, Object>> results = new ArrayList<>();
            for (VotingOption o : opts) {
                List<String> f = forNames.getOrDefault(o.getId(), List.of());
                List<String> a = againstNames.getOrDefault(o.getId(), List.of());
                int decisive = f.size() + a.size();
                int forPct = decisive == 0 ? 0 : Math.round(f.size() * 100f / decisive);
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("name", o.getCandidate().getFullName());
                r.put("decisive", decisive);
                r.put("forPercent", forPct);
                r.put("againstPercent", decisive == 0 ? 0 : 100 - forPct);
                r.put("forCount", f.size());
                r.put("againstCount", a.size());
                r.put("forNames", manager ? new ArrayList<>(f) : List.of());
                r.put("againstNames", manager ? new ArrayList<>(a) : List.of());
                r.put("leader", false);
                results.add(r);
            }
            results.sort((x, y) -> {
                int byPct = (int) y.get("forPercent") - (int) x.get("forPercent");
                return byPct != 0 ? byPct : (int) y.get("forCount") - (int) x.get("forCount");
            });
            if (!removal && !results.isEmpty() && (int) results.get(0).get("decisive") > 0) {
                results.get(0).put("leader", true);
            }
            m.put("results", results);
        }
        return m;
    }
}