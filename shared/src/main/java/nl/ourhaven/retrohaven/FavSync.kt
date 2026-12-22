package nl.ourhaven.retrohaven

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Executors

/** Houdt de favorieten op dit toestel gelijk met de favorieten in RomM. Lukt het niet, dan volgt later een nieuwe poging. */
object FavSync {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var warned = false

    /** onChanged draait op de hoofddraad, alleen als de lijst op dit toestel is veranderd. */
    fun sync(context: Context, onChanged: () -> Unit = {}) {
        val c = context.applicationContext
        io.execute {
            try {
                if (syncNow(c)) main.post(onChanged)
            } catch (e: ApiException) {
                if (e.code == 403 && !warned) {
                    warned = true
                    main.post {
                        Toast.makeText(c, "Favorites can't sync: pair again with collections enabled", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                // geen verbinding: de wijzigingen blijven in de wachtrij
            }
        }
    }

    private fun syncNow(c: Context): Boolean {
        val base = Store.base(c)
        val token = Store.token(c) ?: return false
        val user = Api.userId(base, token)
        Local.setFavUser(c, "$base|$user")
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
}
