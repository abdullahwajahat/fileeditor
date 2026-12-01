package io.github.abdullahwajahat.fileeditor.config;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Who may use FileEditor. */
public final class AccessControl {
    /** Why a change was refused; shown to the player as is. */
    public static final class Refused extends Exception {
        private static final long serialVersionUID = 1L;

        Refused(String message) {
            super(message);
        }
    }

    private final EditorConfig config;
    private final GrantedPlayers granted;
    private final OwnerNames names;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final SecureRandom random = new SecureRandom();

    private record Pending(UUID target, String name, String code, long expires) {
    }

    /** @param granted null if granted.txt couldn't be read; then only owners have access */
    public AccessControl(EditorConfig config, GrantedPlayers granted) {
        this(config, granted, null);
    }

    /** @param names null if owners.txt couldn't be read; then names in allowed-players don't count */
    public AccessControl(EditorConfig config, GrantedPlayers granted, OwnerNames names) {
        this.config = config;
        this.names = names;
        this.granted = granted;
    }

    EditorConfig config() {
        return config;
    }

    public boolean isOwner(UUID id, String name) {
        List<String> listed = config.allowedPlayers();
        return listed.contains(id.toString())
                || names != null && listed.contains(name.toLowerCase(Locale.ROOT)) && names.belongsTo(name, id);
    }

    public boolean isAllowed(UUID id, String name) {
        return isOwner(id, name) || granted != null && granted.contains(id);
    }

    public List<GrantedPlayers.Grant> list(UUID actorId, String actorName) throws Refused {
        requireOwner(actorId, actorName);
        return granted.all();
    }

    /**
     * First step of giving access. The returned code goes only to the owner, who has to type it
     * back, so a command someone else runs as them (or a book they click) can't give access.
     */
    public String requestGrant(UUID actorId, String actorName, UUID targetId, String targetName) throws Refused {
        checkGrant(actorId, actorName, targetId, targetName);
        String code = String.valueOf(100_000 + random.nextInt(900_000));
        pending.put(actorId, new Pending(targetId, targetName, code, System.currentTimeMillis() + 60_000));
        return code;
    }

    public GrantedPlayers.Grant confirmGrant(UUID actorId, String actorName, String code) throws Refused {
        requireOwner(actorId, actorName);
        Pending request = pending.remove(actorId);
        if (request == null || System.currentTimeMillis() > request.expires() || !request.code().equals(code)) {
            throw new Refused("Wrong or expired code. Start again with /files access add.");
        }
        grant(actorId, actorName, request.target(), request.name());
        return new GrantedPlayers.Grant(request.target(), request.name(), actorName);
    }

    void grant(UUID actorId, String actorName, UUID targetId, String targetName) throws Refused {
        checkGrant(actorId, actorName, targetId, targetName);
        try {
            granted.add(targetId, targetName, actorName);
        } catch (IOException e) {
            throw new Refused("Could not save " + GrantedPlayers.FILE_NAME + ", so nothing changed: " + e.getMessage());
        }
    }

    public GrantedPlayers.Grant revoke(UUID actorId, String actorName, String targetNameOrId) throws Refused {
        requireOwner(actorId, actorName);
        List<GrantedPlayers.Grant> found = granted.find(targetNameOrId);
        if (found.isEmpty()) {
            throw new Refused(targetNameOrId + " wasn't given access in game. Players in config.yml "
                    + "can only be removed there.");
        }
        if (found.size() > 1) {
            throw new Refused("More than one player is listed as " + targetNameOrId
                    + ". Use the UUID from /files access list.");
        }
        GrantedPlayers.Grant grant = found.get(0);
        try {
            granted.remove(grant.id());
        } catch (IOException e) {
            throw new Refused(grant.name() + " has no access now, but saving " + GrantedPlayers.FILE_NAME
                    + " failed, so it would come back after a restart: " + e.getMessage());
        }
        return grant;
    }

    private void checkGrant(UUID actorId, String actorName, UUID targetId, String targetName) throws Refused {
        requireOwner(actorId, actorName);
        if (isOwner(targetId, targetName)) {
            throw new Refused(targetName + " already has access from config.yml.");
        }
        if (granted.contains(targetId)) {
            throw new Refused(targetName + " already has access.");
        }
    }

    private void requireOwner(UUID id, String name) throws Refused {
        if (!isOwner(id, name)) {
            throw new Refused("Only players listed in FileEditor's config.yml can manage access.");
        }
        if (granted == null) {
            throw new Refused(GrantedPlayers.FILE_NAME + " can't be read. Fix or delete it on the server, "
                    + "then run /files reload.");
        }
    }
}
