package ar.edu.anden

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val BATERIA_BAJA = 30

/**
 * Estado de la pantalla. La flota completa (fleet) es la fuente; la lista visible y la ficha se derivan.
 * Antes "rows" era a la vez la copia de datos y la lista mostrada, y "detail" era una copia vieja del robot.
 */
data class PanelState(
    val fleet: List<Robot> = emptyList(),
    val reviewed: Set<String> = emptySet(),
    val lowOnly: Boolean = false,
    val selectedId: String? = null,
    val busy: Boolean = false,
    val status: String = ""
) {
    /** Lista visible: el filtro solo afecta esto, nunca la ficha. */
    val rows: List<Robot> get() = if (lowOnly) fleet.filter { it.battery < BATERIA_BAJA } else fleet
    /** La ficha se busca por id en la ronda actual: siempre muestra los datos vigentes. */
    val detail: Robot? get() = fleet.find { it.id == selectedId }
    val detailReviewed: Boolean get() = selectedId != null && selectedId in reviewed
}

class PanelModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = FleetRepository(app)
    // Filtro y selección en SavedStateHandle: sobreviven a la rotación (y a la muerte del proceso).
    private val current = MutableStateFlow(
        PanelState(lowOnly = saved[KEY_LOW] ?: false, selectedId = saved[KEY_SELECTED])
    )
    val state = current.asStateFlow()

    init { load(false) }

    fun inspect(robot: Robot) = select(robot.id)
    fun closeDetail() = select(null)

    fun setLowOnly(value: Boolean) {
        saved[KEY_LOW] = value
        current.update { it.copy(lowOnly = value) }
    }

    fun markReviewed() {
        val id = current.value.selectedId ?: return
        viewModelScope.launch {
            val marcadas = withContext(Dispatchers.IO) {
                repo.markReviewed(id)
                repo.reviewed()
            }
            current.update { it.copy(reviewed = marcadas) }
        }
    }

    fun load(remote: Boolean) {
        if (current.value.busy) return
        current.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val (rows, marcadas) = withContext(Dispatchers.IO) {
                    (if (remote) repo.refresh() else repo.local()) to repo.reviewed()
                }
                // Si la unidad seleccionada ya no está en la ronda, se cierra su ficha.
                if (current.value.selectedId != null && rows.none { it.id == current.value.selectedId }) select(null)
                val status = when {
                    !remote -> "Copia local"
                    rows.isEmpty() -> "Actualización recibida: ronda sin unidades"
                    else -> "Actualización recibida"
                }
                current.update { it.copy(fleet = rows, reviewed = marcadas, status = status) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (rechazo: RondaInvalida) {
                current.update {
                    it.copy(status = "Ronda rechazada: ${rechazo.message}. Se conserva la última copia válida.")
                }
            } catch (error: Exception) {
                current.update { it.copy(status = "Lectura fallida. Podés reintentar.") }
            } finally {
                current.update { it.copy(busy = false) }
            }
        }
    }

    private fun select(id: String?) {
        saved[KEY_SELECTED] = id
        current.update { it.copy(selectedId = id) }
    }

    override fun onCleared() { repo.close() }

    private companion object {
        const val KEY_LOW = "lowOnly"
        const val KEY_SELECTED = "selectedId"
    }
}
