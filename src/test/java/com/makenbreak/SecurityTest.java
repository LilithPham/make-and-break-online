package com.makenbreak;

import com.makenbreak.TestRunner.Test;
import com.makenbreak.http.HttpException;
import com.makenbreak.user.PasswordHasher;
import com.makenbreak.user.Role;
import com.makenbreak.user.SessionManager;
import com.makenbreak.user.User;
import com.makenbreak.user.UserRepository;
import com.makenbreak.user.UserService;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.makenbreak.TestRunner.check;
import static com.makenbreak.TestRunner.equal;
import static com.makenbreak.TestRunner.throwsA;

/** Passwords, sessions and account rules. */
public class SecurityTest {

    private final PasswordHasher hasher = new PasswordHasher(1000);

    private UserService service() throws Exception {
        Path dir = Files.createTempDirectory("mnb-test");
        return new UserService(new UserRepository(dir.resolve("users.json")), hasher, new SessionManager(System::currentTimeMillis), System::currentTimeMillis);
    }

    @Test
    public void passwordsAreSaltedHashes() {
        String h1 = hasher.hash("correct horse"), h2 = hasher.hash("correct horse");
        check(!h1.equals(h2), "two hashes of the same password differ (salt)");
        check(!h1.contains("correct"), "the password is not stored");
        check(hasher.verify("correct horse", h1), "right password");
        check(!hasher.verify("wrong horse", h1), "wrong password");
        check(!hasher.verify("x", "garbage"), "broken hash");
    }

    @Test
    public void firstAccountIsAdminAndNamesAreUnique() throws Exception {
        UserService s = service();
        User a = s.register("Alice", "", "password1");
        equal(Role.ADMIN, a.role(), "first account runs the site");
        equal("alice", a.username(), "usernames are lower case");
        equal(Role.PLAYER, s.register("bob", "Bob", "password1").role(), "second account");
        equal(409, throwsA(HttpException.class, () -> s.register("ALICE", "", "password1")).status(), "name taken");
        equal(400, throwsA(HttpException.class, () -> s.register("x", "", "password1")).status(), "short name");
        equal(400, throwsA(HttpException.class, () -> s.register("carol", "", "short")).status(), "short password");
    }

    @Test
    public void loginSessionsAndBans() throws Exception {
        UserService s = service();
        User admin = s.register("admin", "", "password1");
        User bob = s.register("bob", "", "password1");
        String token = s.login("bob", "password1", "1.2.3.4");
        equal(bob.id(), s.userForToken(token).map(User::id).orElse(null), "session works");
        equal(401, throwsA(HttpException.class, () -> s.login("bob", "nope", "1.2.3.4")).status(), "wrong password");
        s.setBanned(bob.id(), true, admin);
        check(s.userForToken(token).isEmpty(), "a ban ends the session");
        equal(403, throwsA(HttpException.class, () -> s.login("bob", "password1", "1.2.3.4")).status(), "banned users cannot log in");
        equal(400, throwsA(HttpException.class, () -> s.setBanned(admin.id(), true, admin)).status(), "no self-ban");
    }

    @Test
    public void tooManyWrongPasswordsLockTheLogin() throws Exception {
        UserService s = service();
        s.register("dora", "", "password1");
        for (int i = 0; i < 8; i++) throwsA(HttpException.class, () -> s.login("dora", "bad", "9.9.9.9"));
        equal(429, throwsA(HttpException.class, () -> s.login("dora", "password1", "9.9.9.9")).status(), "locked for a while");
        check(s.login("dora", "password1", "8.8.8.8") != null, "other addresses are not affected");
    }
}
