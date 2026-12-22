package nl.ourhaven.retrohaven

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Executors

/** Houdt favorieten, "laatst gespeeld" en status op dit toestel gelijk met RomM. Lukt het niet, dan volgt later een nieuwe poging. */
object FavSync {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var warned = false

    /** onChanged draait op de hoofddraad, alleen als de lijst op dit toestel is veranderd. */
    fun sync(context: Context, onChanged: () -> Unit = {}) {
        val c = context.applicationContext
        io.execute {
            try {
                val base = Store.base(c)
                val token = Store.token(c) ?: return@execute
                val user = Api.userId(base, token)
                Local.setFavUser(c, "$base|$user")
                val favorites = syncFavorites(c, base, token, user)
                val recent = syncRecent(c, base, token)
                val status = syncStatus(c, base, token)
                if (favorites || recent || status) main.post(onChanged)
            } catch (e: ApiException) {
                if (e.code == 403 && !warned) {
                    warned = true
                    main.post {
                        Toast.makeText(c, "Can't sync with RomM: pair again with all permissions on", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                // geen verbinding: de wijzigingen blijven in de wachtrij
            }
        }
    }

    private fun syncFavorites(c: Context, base: String, token: String, user: Int): Boolean {
        val id = Api.favoriteCollection(base, token, user) ?: run {
            // nog geen verzameling in RomM: pas aanmaken als er iets in moet
            Local.queueAllFavorites(c)
            if (Local.favPending(c).none { it.value }) return Local.mergeFavorites(c, emptySet(), emptyList())
            Api.createFavoriteCollection(base, token)
        }
        val pending = Local.favPending(c)
        for (add in listOf(true, false)) {
            val ids = pending.filterValues { it == add }.keys
            if (ids.isNotEmpty()) Api.changeCollection(base, token, id, ids, add)
        }
        Local.favSent(c, pending)
        val remote = Api.collectionRomIds(base, token, id)
        val known = Local.favorites(c).map { it.id }.toSet()
        val fetched = (remote - known).mapNotNull {
            try { Api.game(base, token, it) } catch (e: ApiException) { null }
        }
        return Local.mergeFavorites(c, remote, fetched)
    }

    private fun syncRecent(c: Context, base: String, token: String): Boolean {
        Local.queueOldRecent(c, Api.recentlyPlayed(base, token).map { it.id }.toSet())
        val pending = Local.recentPending(c)
        for ((id, played) in pending) {
            try {
                Api.setLastPlayed(base, token, id, played)
            } catch (e: ApiException) {
                // game bestaat niet meer: uit de wachtrij, anders blijft die hangen
                if (e.code != 404) throw e
            }
            Local.recentSent(c, mapOf(id to played))
        }
        return Local.mergeRecent(c, Api.recentlyPlayed(base, token))
    }

    private fun syncStatus(c: Context, base: String, token: String): Boolean {
        Local.queueOldStatus(c)
        for ((id, chosen) in Local.statusPending(c)) {
            val status = Local.statusOf(c, id)
            try {
                if (chosen || Api.status(base, token, id) == 0) Api.setStatus(base, token, id, status)
            } catch (e: ApiException) {
                if (e.code != 404) throw e
            }
            Local.statusSent(c, id, status)
        }
        return Local.mergeStatus(c, Api.statusGames(base, token))
    }
}
