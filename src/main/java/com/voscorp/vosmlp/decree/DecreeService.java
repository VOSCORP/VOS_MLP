package com.voscorp.vosmlp.decree;

import com.voscorp.vosmlp.audit.AuditAction;
import com.voscorp.vosmlp.audit.AuditService;
import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import com.voscorp.vosmlp.discipline.DisciplinaryNoticeRepository;
import com.voscorp.vosmlp.journal.StudyGroup;
import com.voscorp.vosmlp.messages.LetterCategory;
import com.voscorp.vosmlp.messages.LetterService;
import com.voscorp.vosmlp.notifications.NotificationService;
import com.voscorp.vosmlp.standing.StandingService;
import com.voscorp.vosmlp.standing.StandingType;
import com.voscorp.vosmlp.students.Student;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class DecreeService {
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final RevoteDecreeRepository decrees;
    private final AppUserRepository users;
    private final DisciplinaryNoticeRepository notices;
    private final LetterService letters;
    private final NotificationService notifications;
    private final AuditService audit;
    private final StandingService standing;
    private final long revoteMinutes;
    private final long banMinutes;

    public DecreeService(RevoteDecreeRepository decrees, AppUserRepository users, DisciplinaryNoticeRepository notices,
                         LetterService letters, NotificationService notifications, AuditService audit,
                         StandingService standing,
                         @Value("${vos.decree.revote-minutes:4320}") long revoteMinutes,
                         @Value("${vos.starosta.removal-ban-minutes:4320}") long banMinutes) {
        this.decrees = decrees;
        this.users = users;
        this.notices = notices;
        this.letters = letters;
        this.notifications = notifications;
        this.audit = audit;
        this.standing = standing;
        this.revoteMinutes = revoteMinutes;
        this.banMinutes = banMinutes;
    }

    private StudyGroup groupOf(AppUser u) {
        return u.getLinkedStudent() == null ? null : u.getLinkedStudent().getStudyGroup();
    }

    // ---------- старосты, которых можно снять ----------

    public List<Map<String, Object>> removalCandidates() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (AppUser u : users.findByRole(UserRole.STAROSTA)) {
            Student s = u.getLinkedStudent();
            StudyGroup g = groupOf(u);
            if (s == null || g == null) { continue; }
            long count = notices.countByStudent(s);
            if (count <= 3) { continue; }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("name", u.getFullName());
            m.put("groupName", g.getName());
            m.put("count", count);
            m.put("curatorName", g.getCurator() == null ? "не назначен" : g.getCurator().getFullName());
            list.add(m);
        }
        return list;
    }

    // ---------- снятие ----------

    public String removeStarosta(AppUser admin, Long userId) {
        if (admin.getRole() != UserRole.ADMIN) { return "Снимать старост могут администраторы"; }
        AppUser starosta = userId == null ? null : users.findById(userId).orElse(null);
        if (starosta == null || starosta.getRole() != UserRole.STAROSTA
                || starosta.getLinkedStudent() == null || groupOf(starosta) == null) {
            return "Староста не найден";
        }
        long count = notices.countByStudent(starosta.getLinkedStudent());
        if (count <= 3) { return "Дисциплинарных замечаний не больше трёх: снять нельзя"; }
        StudyGroup group = groupOf(starosta);
        AppUser curator = group.getCurator();
        if (curator == null) { return "У группы нет куратора, указ отправить некому"; }

        // роль, запрет на голосование и кандидатуру
        starosta.setRole(UserRole.STUDENT);
        LocalDateTime banUntil = LocalDateTime.now().plusMinutes(banMinutes);
        starosta.setVotingBannedUntil(banUntil);
        users.save(starosta);

        // указ куратору
        LocalDateTime deadline = LocalDateTime.now().plusMinutes(revoteMinutes);
        decrees.save(new RevoteDecree(group, curator, admin, starosta.getFullName(), count, deadline));
        letters.sendFromSystem(curator, "Указ: переголосование старосты группы " + group.getName(),
                "Администрация сняла с поста старосту " + starosta.getFullName() + ": у него больше трёх дисциплинарных "
                        + "замечаний (" + count + ").\n\nВам нужно провести переголосование старосты группы "
                        + group.getName() + " до " + deadline.format(DT) + ". Создайте голосование на странице «Голосования».\n"
                        + "Если голосование не будет создано в срок, вам автоматически выставится замечание.",
                LetterCategory.INFO, 10);
        notifications.send(curator, "Указ администрации: проведите переголосование старосты группы " + group.getName()
                + " до " + deadline.format(DT) + ".", "/");

        notifications.send(starosta, "Администрация сняла вас с поста старосты (замечаний больше трёх). "
                + "До " + banUntil.format(DT) + " вы не можете голосовать и быть кандидатом.", "/standing");
        for (AppUser u : users.findAll()) {
            StudyGroup g = groupOf(u);
            if ((u.getRole() == UserRole.STUDENT || u.getRole() == UserRole.STAROSTA)
                    && g != null && g.getId().equals(group.getId()) && !u.getId().equals(starosta.getId())) {
                notifications.send(u, "Староста " + starosta.getFullName() + " снят с поста администрацией. "
                        + "Куратор проведёт переголосование.", "/votings");
            }
        }
        audit.log(admin, AuditAction.STAROSTA_REMOVED, starosta.getFullName() + " · " + group.getName(),
                "староста", "студент", "Замечаний: " + count + ". Указ куратору до " + deadline.format(DT));
        return null;
    }

    // ---------- выполнение и просрочка ----------

    // вызывается, когда куратор создал голосование
    public void fulfill(Long groupId, Long votingId) {
        for (RevoteDecree d : decrees.findByStatus(DecreeStatus.OPEN)) {
            if (!d.getStudyGroup().getId().equals(groupId)) { continue; }
            d.fulfill(votingId);
            decrees.save(d);
            notifications.send(d.getIssuedBy(), "Куратор " + d.getCurator().getFullName()
                    + " создал переголосование старосты группы " + d.getStudyGroup().getName() + ".", "/votings/" + votingId);
        }
    }

    // раз в минуту: просроченные указы
    @Scheduled(initialDelay = 50_000, fixedDelay = 60_000)
    public void checkOverdue() {
        for (RevoteDecree d : decrees.findByStatus(DecreeStatus.OPEN)) {
            if (!d.getDeadline().isBefore(LocalDateTime.now())) { continue; }
            d.markOverdue();
            decrees.save(d);
            String group = d.getStudyGroup().getName();
            standing.addRecord(d.getCurator(), StandingType.REMARK,
                    "Не провёл переголосование старосты группы " + group + " в срок по указу администрации", "Система");
            for (AppUser admin : users.findByRole(UserRole.ADMIN)) {
                notifications.send(admin, "Куратор " + d.getCurator().getFullName() + " не провёл переголосование старосты группы "
                        + group + " в срок. Ему выставлено замечание.", "/admin");
            }
            audit.system(AuditAction.DECREE_OVERDUE, d.getCurator().getFullName() + " · " + group,
                    "Указ не выполнен до " + d.getDeadline().format(DT) + ", выставлено замечание");
        }
    }

    // ---------- данные для страниц ----------

    // действующие указы куратора (блок на главной странице)
    public List<Map<String, Object>> openFor(AppUser teacher) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (RevoteDecree d : decrees.findByCuratorAndStatusOrderByDeadlineAsc(teacher, DecreeStatus.OPEN)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("groupId", d.getStudyGroup().getId());
            m.put("groupName", d.getStudyGroup().getName());
            m.put("removedName", d.getRemovedName());
            m.put("deadlineText", d.getDeadline().format(DT));
            list.add(m);
        }
        return list;
    }

    // последние указы для страницы админа
    public List<Map<String, Object>> recent() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (RevoteDecree d : decrees.findTop20ByOrderByIssuedAtDesc()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("groupName", d.getStudyGroup().getName());
            m.put("curatorName", d.getCurator().getFullName());
            m.put("removedName", d.getRemovedName());
            m.put("deadlineText", d.getDeadline().format(DT));
            m.put("statusLabel", d.getStatus().getLabel());
            m.put("statusClass", d.getStatus().getCss());
            list.add(m);
        }
        return list;
    }
}