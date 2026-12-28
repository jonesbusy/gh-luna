package io.github.jonesbusy.ghluna.github;

/**
 * One review thread read whole, with the code it started on and the pull request's head at that moment.
 *
 * @param thread its comments are those GitHub shows: the ones it hides are left out
 * @param title the title of the pull request
 * @param headSha the head of the pull request as this was read
 * @param hunk the diff the thread started on, whose last line is the thread's last line; empty on a whole file
 * @param originalStartLine the first line of a range as it was when the thread started, 0 for one line
 * @param startLeft whether that first line is on the old side of the diff
 * @param hidden how many comments GitHub hides
 * @param unread how many comments GitHub has beyond those read
 */
public record ThreadDetail(
        ReviewThread thread,
        String title,
        String headSha,
        String hunk,
        int originalStartLine,
        boolean startLeft,
        int hidden,
        int unread) {}
