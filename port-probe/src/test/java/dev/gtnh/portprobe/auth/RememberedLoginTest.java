package dev.gtnh.portprobe.auth;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import dev.gtnh.webaccount.AccountCrypto;

public class RememberedLoginTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    private final AtomicLong clock = new AtomicLong(1000);

    private AuthService start(Path world) throws Exception {
        return new AuthService(AuthServiceTest.OPTIONS, new AccountStore(world), clock::get);
    }

    private AuthService.Login login(AuthService service, boolean remember, String previousSession, String previousCode)
        throws Exception {
        AuthService.Attempt attempt = service.begin("player", AccountCrypto.random(), "ip", "");
        return service.finish(
            attempt.id,
            attempt.browser,
            "ip",
            AuthServiceTest.proof(service, attempt, AuthServiceTest.PASSWORD),
            previousSession,
            remember,
            previousCode);
    }

    @Test
    public void rememberedLoginSurvivesRestartAndRenewsSevenDaysFromEachUse() throws Exception {
        Path world = temporary.newFolder()
            .toPath();
        AuthService first = start(world);
        AuthServiceTest.register(first, AuthServiceTest.PLAYER, "player");
        AuthService.Login login = login(first, true, "", "");
        assertTrue(login.rememberCode.matches("[A-Za-z0-9_-]{43}"));
        String persisted = new String(Files.readAllBytes(first.store.file), StandardCharsets.UTF_8);
        assertFalse(persisted.contains(login.rememberCode));
        assertFalse(persisted.contains(login.session.token));
        assertFalse(persisted.contains(login.session.csrf));
        first.clear();
        clock.addAndGet(6 * AuthService.SESSION_TTL);
        AuthService second = start(world);
        assertNull(second.session(login.session.token));
        AuthService.Resume resumed = second.resume(login.rememberCode, "ip", login.session.token);
        assertEquals(AuthServiceTest.PLAYER, resumed.session.uuid);
        assertNotEquals(login.session.token, resumed.session.token);
        assertNotEquals(login.session.csrf, resumed.session.csrf);
        assertEquals(
            clock.get() + AuthService.REMEMBER_TTL,
            second.store.remembered.values()
                .iterator()
                .next().expires);
        // Multiple tabs share the credential, without invalidating each other's requests.
        assertSame(resumed.session, second.resume(login.rememberCode, "ip", resumed.session.token).session);
        second.clear();
        clock.addAndGet(6 * AuthService.SESSION_TTL);
        AuthService third = start(world);
        AuthService.Resume again = third.resume(login.rememberCode, "ip", "");
        assertNotNull(again.session);
        third.clear();
        clock.addAndGet(AuthService.REMEMBER_TTL);
        AuthService expired = start(world);
        assertNull(expired.resume(login.rememberCode, "ip", "").session);
        assertEquals("", expired.resume(login.rememberCode, "ip", "").rememberCode);
        assertNull(
            expired.resume(
                AccountCrypto.random()
                    .replace('+', '-')
                    .replace('/', '_')
                    .replace("=", ""),
                "ip",
                "").session);
    }

    @Test
    public void uncheckedLoginDoesNotPersistAndDisablesPreviousRememberedLogin() throws Exception {
        Path world = temporary.newFolder()
            .toPath();
        AuthService service = start(world);
        AuthServiceTest.register(service, AuthServiceTest.PLAYER, "player");
        AuthService.Login plain = login(service, false, "", "");
        assertEquals("", plain.rememberCode);
        assertTrue(service.store.remembered.isEmpty());
        AuthService restarted = start(world);
        assertNull(restarted.session(plain.session.token));
        AuthService.Login remembered = login(restarted, true, "", "");
        AuthService.Login unchecked = login(restarted, false, remembered.session.token, remembered.rememberCode);
        assertTrue(restarted.store.remembered.isEmpty());
        assertNotNull(restarted.session(unchecked.session.token));
        assertNull(start(world).resume(remembered.rememberCode, "ip", "").session);
    }

    @Test
    public void logoutRevokesOnlyThisBrowserAndPasswordResetRevokesAllBrowsers() throws Exception {
        Path world = temporary.newFolder()
            .toPath();
        AuthService service = start(world);
        AuthServiceTest.register(service, AuthServiceTest.PLAYER, "player");
        AuthService.Login browserA = login(service, true, "", "");
        AuthService.Login browserB = login(service, true, "", "");
        assertFalse(service.logout(browserA.session.token, "wrong", browserA.rememberCode));
        assertEquals(2, service.store.remembered.size());
        assertTrue(service.logout(browserA.session.token, browserA.session.csrf));
        AuthService restarted = start(world);
        assertNull(restarted.resume(browserA.rememberCode, "ip", "").session);
        assertNotNull(restarted.resume(browserB.rememberCode, "ip", "").session);
        restarted.game(
            AuthServiceTest.PLAYER,
            "TestPlayer",
            AuthServiceTest.save(AuthServiceTest.info(restarted, AuthServiceTest.PLAYER), "player", "new password 456")
                .toString());
        assertTrue(restarted.store.remembered.isEmpty());
        assertNull(start(world).resume(browserB.rememberCode, "ip", "").session);
    }

    @Test
    public void failedRenewalCannotAuthenticateAndKeepsPreviousDeadline() throws Exception {
        Path world = temporary.newFolder()
            .toPath();
        AuthService service = start(world);
        AuthServiceTest.register(service, AuthServiceTest.PLAYER, "player");
        AuthService.Login login = login(service, true, "", "");
        long expires = service.store.remembered.values()
            .iterator()
            .next().expires;
        clock.addAndGet(AuthService.SESSION_TTL);
        Files.delete(service.store.file);
        Files.createDirectory(service.store.file);
        Files.write(service.store.file.resolve("blocked"), new byte[] { 1 });
        try {
            service.resume(login.rememberCode, "ip", "");
            fail("Renewal with failed persistence authenticated");
        } catch (java.io.IOException expected) {
            assertEquals(
                expires,
                service.store.remembered.values()
                    .iterator()
                    .next().expires);
            assertNull(service.session(login.session.token));
        }
    }
}
