package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.attendance.AttendanceMark;
import com.voscorp.vosmlp.attendance.AttendanceRecord;
import com.voscorp.vosmlp.attendance.AttendanceRecordRepository;
import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import com.voscorp.vosmlp.discipline.DisciplinaryNotice;
import com.voscorp.vosmlp.discipline.DisciplinaryNoticeRepository;
import com.voscorp.vosmlp.journal.*;
import com.voscorp.vosmlp.students.Student;
import com.voscorp.vosmlp.students.StudentRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// Демо: группа ПО3-24К из 25 студентов с аккаунтами s01…s25 (пароль demo123), куратор teacher1.
// Кандидатами подходят s01, s02, s04, s06. s03 не проходит по посещаемости, s05 по оценке. s07 староста с 4 замечаниями.
@Component
@Order(11)
public class VotingDemoSeed implements CommandLineRunner {
    private static final String[] NAMES = {
            "Абдрахманов Нурсултан", "Бекмуратова Аружан", "Волкова Анна", "Габдуллин Ринат", "Даулетова Мадина",
            "Ермекова Салтанат", "Жумагулов Азамат", "Зайцев Кирилл", "Исмаилова Лейла", "Кенжебаев Арман",
            "Лим Екатерина", "Муратов Бекзат", "Назарова Софья", "Оспанов Жандос", "Петров Игорь",
            "Рахимова Динара", "Сагындыков Ерболат", "Тулегенова Алия", "Умаров Фархад", "Хасенов Тимур",
            "Цой Виктория", "Чингизова Малика", "Шаяхметов Руслан", "Эшимов Данияр", "Юсупова Камила"};

    private final StudyGroupRepository groups;
    private final SubjectRepository subjects;
    private final JournalColumnRepository columns;
    private final JournalEntryRepository entries;
    private final StudentRepository students;
    private final AppUserRepository users;
    private final AttendanceRecordRepository attendance;
    private final TeachingAssignmentRepository assignments;
    private final DisciplinaryNoticeRepository notices;
    private final PasswordEncoder encoder;

    public VotingDemoSeed(StudyGroupRepository groups, SubjectRepository subjects, JournalColumnRepository columns,
                          JournalEntryRepository entries, StudentRepository students, AppUserRepository users,
                          AttendanceRecordRepository attendance, TeachingAssignmentRepository assignments,
                          DisciplinaryNoticeRepository notices, PasswordEncoder encoder) {
        this.groups = groups;
        this.subjects = subjects;
        this.columns = columns;
        this.entries = entries;
        this.students = students;
        this.users = users;
        this.attendance = attendance;
        this.assignments = assignments;
        this.notices = notices;
        this.encoder = encoder;
    }

    private Subject subject(String name) {
        return subjects.findAll().stream().filter(s -> s.getName().equals(name)).findFirst().orElse(null);
    }

    @Override
    public void run(String... args) {
        if (groups.findAll().stream().anyMatch(g -> g.getName().equals("ПО3-24К"))) { return; }
        AppUser teacher1 = users.findByUsername("teacher1").orElse(null);
        AppUser teacher2 = users.findByUsername("teacher2").orElse(null);
        Subject prog = subject("Программирование");
        Subject math = subject("Математика");
        if (teacher1 == null || teacher2 == null || prog == null || math == null) { return; }

        StudyGroup group = groups.save(new StudyGroup("ПО3-24К"));
        group.setCurator(teacher1);
        group = groups.save(group);
        assignments.save(new TeachingAssignment(teacher1, group, prog));
        assignments.save(new TeachingAssignment(teacher2, group, math));

        // по пять занятий по каждому предмету
        Subject[] subjectList = {prog, math};
        List<List<JournalColumn>> cols = new ArrayList<>();
        for (int s = 0; s < subjectList.length; s++) {
            List<JournalColumn> list = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                list.add(columns.save(new JournalColumn(group, subjectList[s],
                        LocalDate.of(2026, 9, 2).plusDays(7L * i + s), ColumnType.LESSON, "тема " + (i + 1))));
            }
            cols.add(list);
        }

        String hash = encoder.encode("demo123");
        for (int i = 0; i < NAMES.length; i++) {
            Student st = new Student(NAMES[i], group.getName());
            st.setStudyGroup(group);
            st = students.save(st);

            AppUser account = new AppUser(String.format("s%02d", i + 1), hash, NAMES[i],
                    i == 6 ? UserRole.STAROSTA : UserRole.STUDENT);
            account.setLinkedStudent(st);
            users.save(account);

            for (int s = 0; s < subjectList.length; s++) {
                for (int c = 0; c < 5; c++) {
                    int score;
                    if (i == 0 || i == 1 || i == 3 || i == 5) { score = 92 + ((i + c) % 8); }   // сильные студенты
                    else if (i == 2) { score = 94; }                                           // сильный, но много пропусков
                    else if (i == 4) { score = s == 0 ? 95 : 88; }                             // по математике нет 90
                    else { score = 68 + ((i * 7 + c * 5 + s * 3) % 22); }                      // остальные 68–89
                    entries.save(new JournalEntry(st, cols.get(s).get(c), score, CellStatus.NORMAL));
                }
            }

            if (i == 2) { // s03: два пропуска без причины из десяти занятий, посещаемость 80%
                attendance.save(new AttendanceRecord(st, cols.get(0).get(0), AttendanceMark.ABSENT, null, false, "Асанов Бауыржан"));
                attendance.save(new AttendanceRecord(st, cols.get(1).get(1), AttendanceMark.ABSENT, null, false, "Касымова Алия"));
            }
            if (i == 6) { // s07: староста с четырьмя дисциплинарными замечаниями
                for (int n = 1; n <= 4; n++) {
                    notices.save(new DisciplinaryNotice(st, null, "Демо: нарушение правил (" + n + ")"));
                }
            }
        }
    }
}