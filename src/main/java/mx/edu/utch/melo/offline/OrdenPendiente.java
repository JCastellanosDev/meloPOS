package mx.edu.utch.melo.offline;

import mx.edu.utch.melo.model.ItemOrden;
import mx.edu.utch.melo.model.Orden;

import java.nio.file.Path;
import java.util.List;

/** Una orden encolada localmente (ver {@link OfflineOrdenQueue}) más el archivo del que se leyó,
 * necesario para poder borrarlo una vez que {@code OrdenSincronizadorService} la sincroniza. */
public record OrdenPendiente(Orden orden, List<ItemOrden> items, Path archivo) {
}
