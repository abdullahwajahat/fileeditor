package io.github.abdullahwajahat.fileeditor.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccessControlTest {
    private static final UUID OWNER = new UUID(0, 1);
    private static final UUID FRIEND = new UUID(0, 2);
    private static final UUID STRANGER = new UUID(0, 3);

    @TempDir
    Path temp;

    private Path file;
    private AccessControl access;

    @BeforeEach
    void setUp() throws IOException {
        file = temp.resolve(GrantedPlayers.FILE_NAME);
        access = load();
    }

    /** What a restart or /files reload does. */
    private AccessControl load() throws IOException {
        return control(List.of(OWNER.toString()), new GrantedPlayers(file));
    }

    private static AccessControl control(List<String> owners, GrantedPlayers granted) {
        return new AccessControl(new EditorConfig(owners, ".", 1024, List.of(), List.of(), true, 14, 16, 2, 100,
                true, 80, 2.5, 0.4f, 400, true, 4.0, List.of()), granted);
    }

    @Test
    void ownersCanGiveAccessAndItSurvivesARestart() throws Exception {
        assertFalse(access.isAllowed(FRIEND, "Friend"));
        access.grant(OWNER, "Owner", FRIEND, "Friend");
        assertTrue(access.isAllowed(FRIEND, "Friend"));
        assertFalse(access.isOwner(FRIEND, "Friend"));
        assertTrue(load().isAllowed(FRIEND, "Renamed"));
        assertFalse(load().isOwner(FRIEND, "Friend"));
        assertEquals("Owner", load().list(OWNER, "Owner").get(0).grantedBy());
    }

    @Test
    void grantedPlayersCannotManageAccess() throws Exception {
        access.grant(OWNER, "Owner", FRIEND, "Friend");
        for (AccessControl a : List.of(access, load())) {
            assertThrows(AccessControl.Refused.class, () -> a.grant(FRIEND, "Friend", STRANGER, "Stranger"));
            assertThrows(AccessControl.Refused.class, () -> a.revoke(FRIEND, "Friend", "Friend"));
            assertThrows(AccessControl.Refused.class, () -> a.list(FRIEND, "Friend"));
            assertThrows(AccessControl.Refused.class, () -> a.grant(STRANGER, "Stranger", STRANGER, "Stranger"));
            assertFalse(a.isAllowed(STRANGER, "Stranger"));
        }
    }

    @Test
    void givingAccessTakesTheCodeOnlyTheOwnerSees() throws Exception {
        String code = access.requestGrant(OWNER, "Owner", FRIEND, "Friend");
        assertFalse(access.isAllowed(FRIEND, "Friend"));
        assertThrows(AccessControl.Refused.class, () -> access.confirmGrant(FRIEND, "Friend", code));
        assertThrows(AccessControl.Refused.class, () -> access.confirmGrant(OWNER, "Owner", "000000"));
        // One wrong guess and the code is gone.
        assertThrows(AccessControl.Refused.class, () -> access.confirmGrant(OWNER, "Owner", code));
        assertFalse(access.isAllowed(FRIEND, "Friend"));
        String again = access.requestGrant(OWNER, "Owner", FRIEND, "Friend");
        assertEquals(FRIEND, access.confirmGrant(OWNER, "Owner", again).id());
        assertTrue(access.isAllowed(FRIEND, "Friend"));
        assertThrows(AccessControl.Refused.class, () -> access.confirmGrant(OWNER, "Owner", again));
        assertThrows(AccessControl.Refused.class, () -> access.requestGrant(FRIEND, "Friend", STRANGER, "Stranger"));
    }

    @Test
    void aNameBelongsToTheFirstAccountThatUsedIt() throws Exception {
        OwnerNames names = new OwnerNames(temp.resolve(OwnerNames.FILE_NAME));
        AccessControl byName = new AccessControl(control(List.of("boss"), null).config(), new GrantedPlayers(file), names);
        assertFalse(byName.isOwner(OWNER, "Boss"));
        names.remember("Boss", OWNER);
        names.remember("BOSS", STRANGER);
        assertTrue(byName.isOwner(OWNER, "Boss"));
        assertFalse(byName.isOwner(STRANGER, "Boss"));
        assertFalse(byName.isOwner(OWNER, "NewName"));
        OwnerNames reloaded = new OwnerNames(temp.resolve(OwnerNames.FILE_NAME));
        assertTrue(reloaded.belongsTo("boss", OWNER));
        assertFalse(reloaded.belongsTo("boss", STRANGER));
        assertFalse(control(List.of("boss"), null).isOwner(OWNER, "Boss"));
        names.remember("bad name", STRANGER);
        assertEquals(1, Files.readAllLines(temp.resolve(OwnerNames.FILE_NAME)).size());
    }

    @Test
    void accessIsByIdNotByName() throws Exception {
        access.grant(OWNER, "Owner", FRIEND, "Friend");
        assertFalse(access.isAllowed(STRANGER, "Friend"));
    }

    @Test
    void ownersCanTakeAccessAway() throws Exception {
        access.grant(OWNER, "Owner", FRIEND, "Friend");
        assertEquals(FRIEND, access.revoke(OWNER, "Owner", "fRiEnD").id());
        assertFalse(access.isAllowed(FRIEND, "Friend"));
        assertFalse(load().isAllowed(FRIEND, "Friend"));
        assertThrows(AccessControl.Refused.class, () -> access.revoke(OWNER, "Owner", "Friend"));
        assertThrows(AccessControl.Refused.class, () -> access.revoke(OWNER, "Owner", OWNER.toString()));
    }

    @Test
    void twoPlayersWithTheSameStoredNameNeedAnId() throws Exception {
        access.grant(OWNER, "Owner", FRIEND, "Same");
        access.grant(OWNER, "Owner", STRANGER, "Same");
        assertThrows(AccessControl.Refused.class, () -> access.revoke(OWNER, "Owner", "Same"));
        access.revoke(OWNER, "Owner", STRANGER.toString());
        assertTrue(access.isAllowed(FRIEND, "Same"));
        assertFalse(access.isAllowed(STRANGER, "Same"));
    }

    @Test
    void refusesOwnersAndRepeats() throws Exception {
        assertThrows(AccessControl.Refused.class, () -> access.grant(OWNER, "Owner", OWNER, "Owner"));
        access.grant(OWNER, "Owner", FRIEND, "Friend");
        assertThrows(AccessControl.Refused.class, () -> access.grant(OWNER, "Owner", FRIEND, "Friend"));
    }

    @Test
    void namesCannotAddLines() throws Exception {
        access.grant(OWNER, "Owner\n" + STRANGER, FRIEND, "Evil\n" + STRANGER + "\tx");
        assertEquals(1, Files.readAllLines(file).size());
        assertFalse(load().isAllowed(STRANGER, "Stranger"));
    }

    @Test
    void aBrokenFileGivesNobodyAccessAndIsNotOverwritten() throws Exception {
        Files.writeString(file, FRIEND + "\tFriend\tOwner\nnot a uuid\n");
        assertThrows(IOException.class, () -> new GrantedPlayers(file));
        AccessControl broken = control(List.of(OWNER.toString()), null);
        assertTrue(broken.isAllowed(OWNER, "Owner"));
        assertFalse(broken.isAllowed(FRIEND, "Friend"));
        assertThrows(AccessControl.Refused.class, () -> broken.grant(OWNER, "Owner", STRANGER, "Stranger"));
        assertTrue(Files.readString(file).contains("not a uuid"));
    }

    @Test
    void removedOwnersLoseTheRightToGiveAccess() throws Exception {
        AccessControl after = control(List.of(), new GrantedPlayers(file));
        assertThrows(AccessControl.Refused.class, () -> after.grant(OWNER, "Owner", FRIEND, "Friend"));
    }

    @Test
    void aFailedSaveGivesNoAccess() throws Exception {
        GrantedPlayers unsaveable = new GrantedPlayers(temp.resolve("missing-folder").resolve("granted.txt"));
        AccessControl a = control(List.of(OWNER.toString()), unsaveable);
        assertThrows(AccessControl.Refused.class, () -> a.grant(OWNER, "Owner", FRIEND, "Friend"));
        assertFalse(a.isAllowed(FRIEND, "Friend"));
    }
}
