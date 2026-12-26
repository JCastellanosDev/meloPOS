# melo POS

Punto de venta de escritorio para negocios de comida. Java 25, JavaFX y MySQL/MariaDB.

## Instalar

1. Instala Java 25 y MySQL o MariaDB (XAMPP sirve).
2. Copia `.env.example` como `.env` y llena el usuario y la contraseña de tu base de datos.
3. **Solo en una instalación nueva**, aplica el esquema:

   ```sh
   mysql -u root -p < src/main/resources/db/schema.sql
   ```

   > `schema.sql` borra y vuelve a crear todas las tablas. Nunca lo corras sobre una base con ventas reales.

4. Inicia la app con `./mvnw javafx:run` (en Windows, `mvnw.cmd javafx:run`).
5. Entra con el PIN `0000`. La app te pedirá crear uno propio.

## Primer día

1. En **Ajustes**, da de alta categorías, productos y personal.
2. En **Inventario**, revisa existencias y stock mínimo.
3. En **Caja**, abre turno antes de cobrar. Sin turno, el cobro no entra al corte.
4. Configura la impresora térmica como predeterminada para imprimir tickets.

## Pruebas

```sh
./mvnw clean test
```
