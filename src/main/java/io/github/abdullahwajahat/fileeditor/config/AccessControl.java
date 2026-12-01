package io.github.abdullahwajahat.fileeditor.config;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Who may use FileEditor. Owners are the players in config.yml; only they can
 * give access to others in game. Players given access that way can use
 * everything else, but can't give or take access.
 */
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

    /** @param granted null if granted.txt couldn't be read; then only owners have access */
    public AccessControl(EditorConfig config, GrantedPlayers granted) {
        this.config = config;
        this.granted = granted;
    }

    public boolean isOwner(UUID id, String name) {
        return config.isAllowed(id, name);
    }

    public boolean isAllowed(UUID id, String name) {
        return isOwner(id, name) || granted != null && granted.contains(id);
    }

    /** Everyone given access in game. Owners only. */
    public List<GrantedPlayers.Grant> list(UUID actorId, String actorName) throws Refused {
        requireOwner(actorId, actorName);
        return granted.all();
    }

    public void grant(UUID actorId, String actorName, UUID targetId, String targetName) throws Refused {
        requireOwner(actorId, actorName);
        if (isOwner(targetId, targetName)) {
            throw new Refused(targetName + " already has access from config.yml.");
        }
        if (granted.contains(targetId)) {
            throw new Refused(targetName + " already has access.");
        }
        try {
            granted.add(targetId, targetName, actorName);
        } catch (IOException e) {
            throw new Refused("Could not save " + GrantedPlayers.FILE_NAME + ", so nothing changed: " + e.getMessage());
        }
    }

    /** Takes away access given in game. Returns whose it was. */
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
