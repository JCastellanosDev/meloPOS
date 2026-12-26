package mx.edu.utch.melo;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import mx.edu.utch.melo.app.AppContext;
import mx.edu.utch.melo.config.Configuracion;
import mx.edu.utch.melo.dao.CategoriaDAO;
import mx.edu.utch.melo.dao.ClienteDAO;
import mx.edu.utch.melo.dao.ControlIntentosPinDAO;
import mx.edu.utch.melo.dao.DashboardDAO;
import mx.edu.utch.melo.dao.DescuentoDAO;
import mx.edu.utch.melo.dao.DetalleOrdenDAO;
import mx.edu.utch.melo.dao.MesaDAO;
import mx.edu.utch.melo.dao.ModificadorDAO;
import mx.edu.utch.melo.dao.OrdenDAO;
import mx.edu.utch.melo.dao.PagoDAO;
import mx.edu.utch.melo.dao.ProductoDAO;
import mx.edu.utch.melo.dao.ReporteDAO;
import mx.edu.utch.melo.dao.SucursalDAO;
import mx.edu.utch.melo.dao.TurnoDAO;
import mx.edu.utch.melo.dao.UsuarioDAO;
import mx.edu.utch.melo.dao.impl.CategoriaDAOImpl;
import mx.edu.utch.melo.dao.impl.ClienteDAOImpl;
import mx.edu.utch.melo.dao.impl.ControlIntentosPinDAOImpl;
import mx.edu.utch.melo.dao.impl.DashboardDAOImpl;
import mx.edu.utch.melo.dao.impl.DescuentoDAOImpl;
import mx.edu.utch.melo.dao.impl.DetalleOrdenDAOImpl;
import mx.edu.utch.melo.dao.impl.MesaDAOImpl;
import mx.edu.utch.melo.dao.impl.ModificadorDAOImpl;
import mx.edu.utch.melo.dao.impl.OrdenDAOImpl;
import mx.edu.utch.melo.dao.impl.PagoDAOImpl;
import mx.edu.utch.melo.dao.impl.ProductoDAOImpl;
import mx.edu.utch.melo.dao.impl.ReporteDAOImpl;
import mx.edu.utch.melo.dao.impl.SucursalDAOImpl;
import mx.edu.utch.melo.dao.impl.TurnoDAOImpl;
import mx.edu.utch.melo.dao.impl.UsuarioDAOImpl;
import mx.edu.utch.melo.db.ConexionDB;
import mx.edu.utch.melo.geo.Geocodificador;
import mx.edu.utch.melo.geo.MapboxGeocodificador;
import mx.edu.utch.melo.geo.MapboxServicioRutas;
import mx.edu.utch.melo.geo.ServicioRutas;
import mx.edu.utch.melo.nav.Navigator;
import mx.edu.utch.melo.nav.Pantalla;
import mx.edu.utch.melo.nav.SceneManager;
import mx.edu.utch.melo.offline.OrdenSincronizadorService;
import mx.edu.utch.melo.security.AccesoDenegadoException;
import mx.edu.utch.melo.sesion.SesionActual;
import mx.edu.utch.melo.view.Dialogos;
import mx.edu.utch.melo.view.Tipografia;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Composition root: aquí, y solo aquí, se construyen la conexión a base de
 * datos, todos los DAO y el AppContext que se inyecta al resto de la app.
 */
public class HelloApplication extends Application {

    private static final Logger LOG = Logger.getLogger(HelloApplication.class.getName());

    @Override
    public void start(Stage stage) {
        Tipografia.cargar();
        Thread.setDefaultUncaughtExceptionHandler(HelloApplication::avisarErrorNoManejado);
        stage.setTitle("melo - Terminal de Ventas");


        stage.initStyle(StageStyle.UNDECORATED);
        stage.setResizable(false);

        SceneManager sceneManager = new SceneManager(stage);
        AppContext contexto = construirContexto(sceneManager);
        sceneManager.setContexto(contexto);

        // Modo Offline: reintenta cada 30s las órdenes que quedaron encoladas localmente porque
        // MySQL no respondió al crearlas (ver VentaService.persistir, offline.OfflineOrdenQueue).
        new OrdenSincronizadorService(contexto.getOrdenesPendientes(), contexto.getVentaService()).start();

        sceneManager.navigateTo(Pantalla.LOGIN);
        stage.setMaximized(true);
        stage.show();
    }

    /** Último recurso: el empleado debe ver qué pasó, no un botón que no responde. */
    private static void avisarErrorNoManejado(Thread hilo, Throwable error) {
        LOG.log(Level.SEVERE, "Error no manejado en " + hilo.getName(), error);
        Throwable causa = error;
        while (causa.getCause() != null && !(causa instanceof AccesoDenegadoException)) {
            causa = causa.getCause();
        }
        boolean sinPermiso = causa instanceof AccesoDenegadoException;
        Platform.runLater(() -> Dialogos.aviso(
                sinPermiso ? "Sin permiso" : "Algo salió mal",
                sinPermiso ? "Tu rol no tiene acceso a esta función. Pide ayuda a un administrador."
                        : "La operación no se completó. Intenta de nuevo; si sigue fallando, reinicia melo."));
    }

    private AppContext construirContexto(Navigator navigator) {
        ConexionDB conexionDB = ConexionDB.getInstancia();

        UsuarioDAO usuarioDAO = new UsuarioDAOImpl(conexionDB);
        SucursalDAO sucursalDAO = new SucursalDAOImpl(conexionDB);
        CategoriaDAO categoriaDAO = new CategoriaDAOImpl(conexionDB);
        ClienteDAO clienteDAO = new ClienteDAOImpl(conexionDB);
        ModificadorDAO modificadorDAO = new ModificadorDAOImpl(conexionDB);
        MesaDAO mesaDAO = new MesaDAOImpl(conexionDB);
        TurnoDAO turnoDAO = new TurnoDAOImpl(conexionDB);
        ProductoDAO productoDAO = new ProductoDAOImpl(conexionDB);
        OrdenDAO ordenDAO = new OrdenDAOImpl(conexionDB);
        DetalleOrdenDAO detalleOrdenDAO = new DetalleOrdenDAOImpl(conexionDB);
        PagoDAO pagoDAO = new PagoDAOImpl(conexionDB);
        ReporteDAO reporteDAO = new ReporteDAOImpl(conexionDB);
        DashboardDAO dashboardDAO = new DashboardDAOImpl(conexionDB);
        ControlIntentosPinDAO controlIntentosPinDAO = new ControlIntentosPinDAOImpl(conexionDB);
        DescuentoDAO descuentoDAO = new DescuentoDAOImpl(conexionDB);

        SesionActual sesion = new SesionActual();

        String mapboxToken = Configuracion.obtener("mapbox.token", "");
        Geocodificador geocodificador = new MapboxGeocodificador(mapboxToken);
        ServicioRutas servicioRutas = new MapboxServicioRutas(mapboxToken);

        return new AppContext(navigator, sesion, geocodificador, usuarioDAO, sucursalDAO, categoriaDAO,
                clienteDAO, modificadorDAO, mesaDAO, turnoDAO, productoDAO, ordenDAO, detalleOrdenDAO, pagoDAO,
                reporteDAO, dashboardDAO, servicioRutas, controlIntentosPinDAO, descuentoDAO, conexionDB);
    }
}
