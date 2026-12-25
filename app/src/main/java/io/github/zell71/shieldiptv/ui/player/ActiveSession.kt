package io.github.zell71.shieldiptv.ui.player

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.session.MediaSession

/**
 * The one media session, for whichever player is in use. It's how "pause" by voice and a remote's play
 * button reach the player. It shows the channel's or the title's name and never an address.
 */
class ActiveSession(private val context: Context) {
    private var player: Player? = null
    private var session: MediaSession? = null

    fun use(next: Player) {
        if (player === next && session != null) return
        session?.release()
        player = next
        // Playing matters more than voice control, so a TV that won't make a session still plays.
        session = runCatching { MediaSession.Builder(context, next).setId("shield-iptv").build() }.getOrNull()
    }

    /** Ends the session, unless another player has taken it over already. */
    fun release(from: Player) {
        if (player !== from) return
        session?.release()
        session = null
        player = null
    }
}
