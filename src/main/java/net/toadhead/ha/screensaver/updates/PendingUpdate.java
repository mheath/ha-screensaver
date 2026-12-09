package net.toadhead.ha.screensaver.updates;

/**
 * Something Home Assistant can update that has an update waiting.
 *
 * @param id the update entity id
 * @param name what to call it, usually its device's name
 * @param pinned whether it's configured to be shown first
 * @param installedVersion the version installed now, or {@code null} if not known
 * @param latestVersion the version available, or {@code null} if not known
 * @param installing whether the update is being installed right now
 */
public record PendingUpdate(String id, String name, boolean pinned, String installedVersion, String latestVersion,
		boolean installing) {

}
