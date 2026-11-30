# Plan de Tests — Partidas (JUnit 5 + Mockito)

| | |
|---|---|
| **Versión** | 1.0 |
| **Fecha** | 2026-11-30 |
| **Responsable** | Arielito |
| **Audiencia** | Quien implemente los tests de `ingame-service` (y del tramo de partidas del BFF) |
| **Estado** | **Implementado completo (2026-11-30).** `ingame-service`: **355 tests en verde**. `bff-service`: **28 tests en verde**. Ya no queda ningún `bug-conocido`: todos los bugs de §6 se arreglaron y sus tests quedaron como regresión. La exclusión del tag en los `pom.xml` se mantiene para futuros bugs documentados. Arreglados durante la implementación y convertidos en regresión: MUSTER (DT-20), slot lateral (DT-21), el 204 de match-result (DT-18), el líder leído del mazo (DT-15) y los menores de DT-19. §7 (`@DataJpaTest`) implementado en `RepositoriosJpaTest` con H2 en modo MySQL. |

---

## 1. Objetivo y alcance

Cubrir **todo el comportamiento de las partidas** con tests unitarios y de *slice* (solo una capa de Spring levantada) usando JUnit 5, Mockito y AssertJ, sin base de datos real.

**Entra:**

| Componente | Clase | Qué se prueba |
|---|---|---|
| Máquina de estados de cartas | `CartaPartidaStateMachine` | Las 16 combinaciones de zona origen → destino. |
| Cálculo de fuerza y clima | `HabilidadService` (métodos públicos de cálculo) | Héroes, clima, cuerno, moral, enlace, berserker, efectos de líder. |
| Habilidades al jugar | `HabilidadService.procesarAlJugar` | Las 9 habilidades activas y sus errores. |
| Líderes | `LiderService` | Las 18 habilidades `LIDER_*`. |
| Orquestación | `PartidaService` | Crear, consultar, mulligan, jugar carta, pasar, usar líder, resolución de ronda, fin y notificación, armado del DTO. |
| API REST | `PartidaController` + `GlobalExceptionHandler` | Rutas, códigos HTTP, seguridad, formato de error. |
| Cliente saliente | `JugadorServiceClient` | Llamada a `match-result`. |
| BFF | `IngameServiceClient` (métodos de partida), `PartidaGatewayController` | Reenvío y propagación de errores. |
| Escenarios completos | Varios componentes reales juntos | Partidas enteras simuladas de principio a fin. |

**No entra:** mazos y desbloqueo (tendrán su propio plan), `solicitud-service` y tests contra MySQL. Al final se propone un `@DataJpaTest` opcional para la única query JPQL.

---

## 2. Estrategia

```mermaid
flowchart BT
    A["Nivel 1 — Unitarios puros<br/>StateMachine, cálculos de HabilidadService<br/>sin mocks · ~70 tests · milisegundos"]
    B["Nivel 2 — Unitarios con Mockito<br/>procesarAlJugar, LiderService, PartidaService,<br/>JugadorServiceClient, IngameServiceClient (BFF)<br/>~150 tests"]
    C["Nivel 3 — Slice web<br/>@WebMvcTest PartidaController (ingame y BFF)<br/>~30 tests"]
    D["Nivel 4 — Escenarios sociables<br/>servicios reales + repositorio falso en memoria<br/>~12 partidas completas"]
    A --> B --> C --> D
```

*Qué responde:* cuántos tests hay de cada tipo y qué aísla cada nivel. La base es ancha porque la mayor parte del riesgo está en las reglas de cálculo y en la orquestación, que se prueban rápido y sin Spring.

**Criterios:**

- **Nivel 1:** sin mocks. Si un método solo recibe listas y devuelve un número, no hace falta Mockito.
- **Nivel 2:** se mockea todo lo que cruza un límite (repositorios, cliente HTTP, `LiderService` cuando se prueba `PartidaService`). **`CartaPartidaStateMachine` se usa siempre real**: es lógica pura y mockearla escondería errores de transición.
- **Nivel 4:** `PartidaService`, `HabilidadService`, `LiderService` y la máquina de estados reales, con un repositorio de cartas en memoria (§4.2). Así se detectan errores de integración entre servicios que los mocks no ven.

---

## 3. Fase 0 — Prerrequisitos (antes del primer test)

| # | Tarea | Por qué | Archivo |
|---|---|---|---|
| F0-1 | **Arreglar o borrar `IngameServiceApplicationTests`.** Está en el paquete `com.arimar.gwent.ingame_service` y la aplicación en `com.arimar.gwent.ingameservice`. `@SpringBootTest` busca la configuración en los paquetes padre del test y no la encuentra, así que `mvn test` falla hoy. Además necesitaría MySQL. | Sin esto no corre ningún test. | `src/test/java/com/arimar/gwent/ingame_service/` |
| F0-2 | Agregar `spring-security-test` (scope `test`). | Para usar `jwt()` en los tests de controller. | `ingame-service/pom.xml`, `bff-service/pom.xml` |
| F0-3 | **Hacer inyectable el `Random`.** Hoy `PartidaService`, `HabilidadService` y `LiderService` tienen `private final Random random = new Random()`. Propuesta: quitar el inicializador, declararlo como dependencia del constructor y publicar un `@Bean Random` en una `@Configuration`. En los tests se pasa `new Random(42)` o un mock. | Turno inicial, robo, mulligan, revelar mano y descartar-robar son aleatorios. Sin control, los tests sobre esos resultados no son repetibles. | Los 3 servicios + nueva config |
| F0-4 | (Opcional) Inyectar `Clock` para `finishedAt`. | Permite comprobar la fecha exacta. Sin esto, alcanza con `isNotNull()`. | `PartidaService` |
| F0-5 | (Opcional) Plugin JaCoCo con reporte en `mvn verify`. | Medir la cobertura objetivo de §8. | `pom.xml` |

Si no se quiere tocar código de producción en F0-3, la alternativa es `ReflectionTestUtils.setField(service, "random", new Random(42))`. Funciona con campos `final` de instancia en Java 21, pero acopla el test al nombre del campo. Se recomienda el refactor.

---

## 4. Infraestructura de test compartida

### 4.1 Fábrica de datos (`PartidaFixtures`)

Una clase en `src/test/java/.../support/` con *builders* para no repetir el armado de entidades. Cada `CartaPartida` **necesita un `id`** (el código compara ids en mulligan, decoy, revelar mano) y un `CartaCatalogo` no nulo.

```java
public final class PartidaFixtures {
    public static final UUID J1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID J2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final AtomicLong IDS = new AtomicLong(1);

    public static CartaCatalogo unidad(String nombre, FilaCarta fila, int fuerza) { ... }
    public static CartaCatalogo heroe(String nombre, FilaCarta fila, int fuerza) { ... }
    public static CartaCatalogo conHabilidad(CartaCatalogo base, HabilidadCarta h) { ... }
    public static CartaCatalogo clima(String nombre, FilaCarta fila) { ... }
    public static CartaCatalogo especial(HabilidadCarta h) { ... }
    public static CartaCatalogo lider(Faccion f, HabilidadCarta h) { ... }

    public static CartaPartida en(Partida p, UUID jugador, CartaCatalogo c, ZonaCarta zona, FilaCarta fila) {
        CartaPartida cp = new CartaPartida();
        cp.setId(IDS.getAndIncrement());
        cp.setPartida(p); cp.setJugadorId(jugador); cp.setCartaCatalogo(c);
        cp.setZona(zona); cp.setFilaEnCampo(fila);
        p.getCartas().add(cp);            // Buen clima, limpiar clima y barajar cementerios leen partida.getCartas()
        return cp;
    }

    public static Partida partidaEnCurso(Mazo m1, Mazo m2) { ... } // estado EN_CURSO, ronda 1, 2 vidas, turno J1, id 100L
}
```

### 4.2 Repositorio de cartas en memoria (`MesaEnMemoria`)

`PartidaService`, `HabilidadService` y `LiderService` consultan `CartaPartidaRepository` muchas veces por zona. Stubear cada llamada a mano es frágil, así que se usa un mock de Mockito **respaldado por una lista**:

```java
public final class MesaEnMemoria {
    private final List<CartaPartida> cartas = new ArrayList<>();
    public final CartaPartidaRepository repo = mock(CartaPartidaRepository.class);

    public MesaEnMemoria() {
        when(repo.findByPartidaAndJugadorIdAndZona(any(), any(), any())).thenAnswer(inv ->
            cartas.stream()
                  .filter(c -> c.getPartida().getId().equals(inv.<Partida>getArgument(0).getId())
                            && c.getJugadorId().equals(inv.getArgument(1))
                            && c.getZona() == inv.getArgument(2))
                  .collect(Collectors.toCollection(ArrayList::new)));   // mutable: mulligan hace remove/add
        when(repo.findByPartidaAndJugadorId(any(), any())).thenAnswer(...);
        when(repo.findById(any())).thenAnswer(inv -> cartas.stream()
                  .filter(c -> c.getId().equals(inv.getArgument(0))).findFirst());
        when(repo.save(any())).thenAnswer(inv -> registrar(inv.getArgument(0)));
        when(repo.saveAll(any())).thenAnswer(inv -> { inv.<Iterable<CartaPartida>>getArgument(0).forEach(this::registrar); return inv.getArgument(0); });
    }
    // registrar(): asigna id si falta y agrega a la lista si no estaba (misma instancia = misma carta)
}
```

Puntos clave:
- **Devolver listas mutables** (`ArrayList`): `mulligan()` hace `mano.remove(...)` y `mazo.add(...)` sobre lo que devuelve el repo. Con `List.of()` o `.toList()` el test fallaría por `UnsupportedOperationException`, no por un bug.
- Las instancias son las mismas que modifica el servicio, igual que en un `EntityManager` real. Por eso los cambios de zona se ven en la consulta siguiente.
- Se usa en todos los tests de Nivel 2 que tocan cartas y en todo el Nivel 4.

### 4.3 Mocks del resto de `PartidaService`

```java
@BeforeEach
void setUp() {
    when(partidaRepo.save(any())).thenAnswer(inv -> {
        Partida p = inv.getArgument(0);
        if (p.getId() == null) p.setId(100L);
        return p;
    });
    when(rondaRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    service = new PartidaService(partidaRepo, mesa.repo, rondaRepo, mazoRepo,
                                 new CartaPartidaStateMachine(), habilidadService, liderService,
                                 jugadorClient /*, new Random(42) tras F0-3 */);
}
```

Se construye a mano en lugar de `@InjectMocks` porque se mezclan dependencias reales y mocks.

### 4.4 Convenciones

- Una clase de test por clase de producción, con `@Nested` por método público y `@DisplayName` en español.
- Nombres de método: `accion_condicion_resultado`, por ejemplo `jugarCarta_fueraDeTurno_lanza409`.
- Errores de negocio con un helper:
  ```java
  static void assertStatus(ThrowingCallable call, HttpStatus status, String fragmentoMensaje) {
      assertThatThrownBy(call).isInstanceOf(ResponseStatusException.class)
          .satisfies(e -> {
              assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(status);
              assertThat(((ResponseStatusException) e).getReason()).contains(fragmentoMensaje);
          });
  }
  ```
- Tablas de casos con `@ParameterizedTest` + `@MethodSource` o `@CsvSource`.
- Los tests que **documentan un bug sospechado** llevan `@Tag("bug-conocido")` y una referencia al DT. Se escriben con el comportamiento **correcto** esperado, así que fallan hasta que se arregle. Para no romper el build, `pom.xml` los excluye por defecto (ver §9, comandos).

---

## 5. Casos de prueba

Notación de las columnas: **Dado** = estado inicial; **Cuando** = acción; **Entonces** = resultado esperado. Los ids sirven para referenciar el caso en commits y revisiones.

### 5.1 `CartaPartidaStateMachineTest` — Nivel 1

| ID | Caso | Entonces |
|---|---|---|
| SM-01 | `@ParameterizedTest` con las 9 transiciones permitidas (MAZO→MANO, MANO→MAZO, MANO→CAMPO, MANO→CEMENTERIO, CAMPO→CEMENTERIO, CAMPO→MANO, CEMENTERIO→CAMPO, CEMENTERIO→MANO, CEMENTERIO→MAZO), cada una con su método público. | La zona cambia al destino. |
| SM-02 | `@ParameterizedTest` con las 7 transiciones prohibidas (MAZO→CAMPO, MAZO→CEMENTERIO, MAZO→MAZO, MANO→MANO, CAMPO→MAZO, CAMPO→CAMPO, CEMENTERIO→CEMENTERIO). | `IllegalStateException` con origen, destino e id en el mensaje; **la zona no cambia**. |
| SM-03 | `jugar(carta, DISTANCIA)` | `filaEnCampo = DISTANCIA`. |
| SM-04 | `jugar(carta, null)` (especiales instantáneos) | CAMPO con `filaEnCampo = null`, sin excepción. |
| SM-05 | `descartar` desde CAMPO con fila | `filaEnCampo = null`. |
| SM-06 | `retornarAMano` | `filaEnCampo = null`. |
| SM-07 | `revivirCarta(carta, ASEDIO)` | CAMPO + `filaEnCampo = ASEDIO`. |
| SM-08 | `usarInstantaneo`, `tomarDelCementerio`, `devolverCementerioAlMazo` | **No** tocan `filaEnCampo` (documenta el comportamiento actual). |
| SM-09 🐞 | Zona origen `null` (carta mal construida) | Esperado: `IllegalStateException` con mensaje claro. **Confirmado que hoy falla:** `TRANSICIONES` es un `Map.of()`, que lanza `NullPointerException` al consultar una clave `null`. |

### 5.2 `HabilidadServiceCalculoTest` — Nivel 1

Se instancia `HabilidadService` con mocks vacíos (los métodos de cálculo no usan el repo). Referencia: [AbilityRules.md §Orden de precedencia](../../AbilityRules.md).

**`resolverClimaActivo`**

| ID | Dado | Entonces |
|---|---|---|
| HC-01 | Sin cartas de clima | Conjunto vacío. |
| HC-02 | Escarcha en el campo de J1 | `{CUERPO_A_CUERPO}`: afecta a ambos jugadores aunque esté en un solo campo. |
| HC-03 | Escarcha en J1 y Niebla en J2 | `{CUERPO_A_CUERPO, ASEDIO}`. |
| HC-04 | Dos Escarchas | `{CUERPO_A_CUERPO}`, sin duplicar. |
| HC-05 | Tormenta de Skellige (fila `null`) | `{DISTANCIA, ASEDIO}`. |
| HC-06 | Carta CLIMA sin fila y sin habilidad Tormenta | No agrega nada. |

**`calcularFuerzaTotal` / `calcularFilaPublica`**: `@ParameterizedTest` sobre una tabla de escenarios.

| ID | Fila | Entonces (total) |
|---|---|---|
| HC-10 | Vacía | 0 |
| HC-11 | 5 + 3, sin modificadores | 8 |
| HC-12 | Unidad con `fuerza = null` (decoy en fila) | Suma 0, sin NPE. |
| HC-13 | Héroe 10 + unidad 5, con clima | 10 + 1 = 11 (héroe inmune). |
| HC-14 | Clima + `LIDER_HALF_WEATHER`, unidades 5 y 4 | ceil(5/2) + ceil(4/2) = 3 + 2 = 5. |
| HC-15 | Cuerno, héroe 10 + unidad 5 | 10 + 5×2 = 20 (el cuerno no dobla héroes). |
| HC-16 | Cuerno + clima, unidad 5 | 1 (con clima no se aplica el factor). |
| HC-17 | Cuerno + líder doble en esa fila, unidad 5 | 5 × 4 = 20 (factores acumulables). |
| HC-18 | 3 copias de una unidad 4 con `ENLACE_APRETADO` | 3 × (4×3) = 36. |
| HC-19 | 2 copias de 3 con `VINCULO_ESTRECHO` + 1 unidad distinta de 2 | 2 × (3×2) + 2 = 14. |
| HC-20 | `ENLACE` + clima | Cada copia vale 1 (el clima gana sobre el enlace). |
| HC-21 | 1 `REFUERZO_MORAL` 3 + dos unidades 2 | 3 + 3 + 3 = 9 (no se suma a sí misma). |
| HC-22 | 2 `REFUERZO_MORAL` 1 | Cada una +1 → 2 + 2 = 4. |
| HC-23 | `MORAL` en una fila no afecta a otra fila | — |
| HC-24 | `MORAL` + héroe en la fila | El héroe no recibe el +1. |
| HC-25 | Berserker transformado con `fuerzaTransformada = 14` | Cuenta 14. |
| HC-26 | Berserker `transformado = true` con `fuerzaTransformada = null` | Usa la fuerza base. |
| HC-27 | Espía 4 con `liderDobleEspias = true` | 8. |
| HC-28 | Espía 4 doble + cuerno | 16. |
| HC-29 | `liderHabilidad = LIDER_DOUBLE_SIEGE`, `liderUsado = false` | Sin efecto. |
| HC-30 | `LIDER_DOUBLE_SIEGE` usado | Solo la fila ASEDIO ×2. |
| HC-31 | Carta de clima y slot lateral en la fila | `filtrarFilaUnidades` los excluye: no suman. |
| HC-32 | `tieneHorn` con cuerno en otra fila | `false`. |

**`fuerzaEfectivaParaScorch`**

| ID | Caso | Entonces |
|---|---|---|
| HC-40 | Unidad 6 sin modificadores | 6 |
| HC-41 | Unidad 6 con clima en su fila | 1 |
| HC-42 | Héroe 10 con clima | 10 |
| HC-43 | `ENLACE` ×2 de 4 | 8 |
| HC-44 | `MORAL` en la fila del dueño (campo J2) | Suma el bonus contando la fila de J2, no la de J1. |
| HC-45 | `campoJ1` vacío y la carta es de J2 | Usa la fila de J2 (caso límite de `campoJ1.get(0)`). |
| HC-46 | Fuerza 0 | 0 |
| HC-47 | Unidad con cuerno en su fila | Documenta que **no** incluye el cuerno; confirmar contra AbilityRules (caso "SCORCH sobre…"). |

### 5.3 `HabilidadServiceAlJugarTest` — Nivel 2 (`MesaEnMemoria`)

| ID | Habilidad | Dado / Cuando | Entonces |
|---|---|---|---|
| HA-01 | `NINGUNA` y pasivas | Jugar una carta sin habilidad activa | No consulta ni guarda nada en el repo (`verifyNoInteractions` salvo el log). |
| HA-10 | `ESPIA` | J1 juega espía; mazo de J1 con 5 cartas | La carta pasa a `jugadorId = J2` en la misma fila; J1 tiene 2 cartas más en MANO. |
| HA-11 | `ESPIA` | Mazo de J1 con 1 carta | Roba 1, sin error. |
| HA-12 | `ESPIA` | Mazo vacío | No roba, sin error. |
| HA-20 | `MEDICO` | `reviveCartaId = null` | Sin efecto. |
| HA-21 | `MEDICO` | Unidad no héroe en el cementerio propio | Pasa a CAMPO en su fila. |
| HA-22 | `MEDICO` | Objetivo `AGIL` + `reviveFila = DISTANCIA` | CAMPO, DISTANCIA. |
| HA-23 | `MEDICO` | Objetivo `AGIL` sin `reviveFila` | 422 "Agile cards require a row". |
| HA-24 | `MEDICO` | Objetivo `AGIL` con `reviveFila = ASEDIO` | 422. |
| HA-25…29 | `MEDICO` | Objetivo inexistente / del oponente / de otra partida / no está en cementerio / es héroe / no es UNIDAD | 404 / 422 con el mensaje correspondiente. |
| HA-30 | `MEDICO` | Revive una carta con `MUSTER` o `ESPIA` | La habilidad del revivido **no** se dispara (documenta comportamiento actual; contrastar con AbilityRules "MEDICO revive carta con MUSTER"). |
| HA-40 🐞 | `MUSTER` | 2 copias en el mazo, 1 en la mano | Esperado: las 2 del mazo van a CAMPO en la fila de la jugada; la de la mano no se mueve. **Confirmado que hoy falla:** `IllegalStateException` MAZO → CAMPO. |
| HA-31 🐞 | `MEDICO` | Revive un Berserker con `transformado = true` | Esperado (AbilityRules): `transformado = false`. **Confirmado que hoy queda en `true`.** |
| HA-41 | `MUSTER` | Sin copias en el mazo | Sin efecto. |
| HA-42 | `MUSTER` | Copias en el mazo del oponente | No se mueven. |
| HA-50 | `DECOY` | `targetCartaId = null` | 422 "DECOY requires a target". |
| HA-51 | `DECOY` | Unidad no héroe propia en CAMPO, fila DISTANCIA | Objetivo a MANO (fila `null`); decoy toma `filaEnCampo = DISTANCIA`. |
| HA-52…55 | `DECOY` | Objetivo inexistente / del oponente / otra partida / no está en CAMPO / es héroe | 404 / 422. |
| HA-56 🐞 | `DECOY` | Objetivo = carta de **clima** propia en el campo | Esperado: 422. Hoy **la devuelve a la mano** (no se valida el tipo). `@Tag("bug-conocido")`. |
| HA-57 🐞 | `DECOY` | Objetivo = **cuerno en slot lateral** | Esperado: 422. Hoy lo devuelve a la mano. |
| HA-58 | `DECOY` | Objetivo = Berserker transformado | Vuelve a la mano; documentar si `transformado` se resetea (hoy **no**: queda `true`). Contrastar con AbilityRules "DECOY sobre Berserker transformado". |
| HA-60 | `CLIMA_LIMPIO` | 2 climas en CAMPO (uno por jugador) + Buen clima | Los 3 a CEMENTERIO. |
| HA-61 | `CLIMA_LIMPIO` | Sin clima | Solo Buen clima a CEMENTERIO. |
| HA-62 | `CLIMA_LIMPIO` | Clima en MANO | No se toca. |
| HA-70 | `SCORCH` | Total de ambos campos < 10 | No destruye nada. |
| HA-71 🐞 | `SCORCH` (especial) | Total < 10 | Esperado: la carta Scorch va a CEMENTERIO igual. Hoy **queda en CAMPO con fila `null`** hasta el fin de la ronda, porque el `return` temprano saltea el descarte propio. Lo mismo con "sin candidatos" y `maxFuerza <= 0`. |
| HA-72 | `SCORCH` | Unidad más fuerte 8 en J1 y 8 en J2 | Destruye ambas. |
| HA-73 | `SCORCH` | Solo héroes superan el umbral | No destruye héroes; destruye la más fuerte no héroe. |
| HA-74 | `SCORCH` | Unidad 6 bajo clima (vale 1) frente a otra 3 sin clima | Destruye la de 3. |
| HA-75 | `SCORCH` (especial) con efecto | Destruye y la carta Scorch va a CEMENTERIO. |
| HA-76 | `SCORCH` en una **unidad** | La unidad que lo trae no se autodescarta. Si es la más fuerte y no es héroe, **se destruye a sí misma** (documentar). |
| HA-80 | `SCORCH_FILA` | Fila enemiga igual a la de la carta suma ≥ 10 (incluye héroes y cuerno) | Destruye la más fuerte no héroe de **esa** fila enemiga. |
| HA-81 | `SCORCH_FILA` | Fila enemiga < 10 | Sin efecto. |
| HA-82 | `SCORCH_FILA` | Cuerno enemigo lleva la fila de 6 a 12 | Activa. |
| HA-83 | `SCORCH_FILA` | Unidades propias en la misma fila | No se tocan. |
| HA-90 | `BERSERKER` | Mardroeme ya en el slot lateral de esa fila | `transformado = true`. |
| HA-91 | `BERSERKER` | Mardroeme en otra fila | No se transforma. |
| HA-92 | `MARDROEME` | 2 berserkers en la fila, 1 en otra | Transforma solo los 2. |
| HA-93 | `MARDROEME` | Fila `null` | Sin efecto. |

### 5.4 `LiderServiceTest` — Nivel 2 (`MesaEnMemoria` + `HabilidadService` real)

Se usa `HabilidadService` real porque `LiderService` delega en él los cálculos de Scorch; mockearlo obligaría a reescribir esos cálculos en el test.

| ID | Habilidad | Caso | Entonces |
|---|---|---|---|
| LS-00 | — | Mazo sin líder | 422 "Your deck has no leader assigned". |
| LS-01 | `NINGUNA`, `LIDER_DRAW_EXTRA`, `LIDER_CANCEL_LEADER` | Activación manual | 422 "Leader has no active ability". |
| LS-02 | J2 usa su líder | Lee el líder de `mazoJugadorDos`, no el de J1. |
| LS-10 | `LIDER_CLEAR_WEATHER` | Climas en ambos campos | Todos a CEMENTERIO; unidades intactas. |
| LS-11 | `LIDER_CLEAR_WEATHER` | Sin climas | Sin efecto, sin error. |
| LS-20 | `LIDER_PICK_FOG` | "Niebla espesa" en el mazo | MAZO → CAMPO en ASEDIO (pasando por MANO). |
| LS-21 | `LIDER_PICK_RAIN` / `LIDER_PICK_FROST` | Ídem con su carta | Fila del catálogo. |
| LS-22 | `LIDER_PICK_*` | Nombre con otra capitalización ("NIEBLA ESPESA") | La encuentra (`equalsIgnoreCase`). |
| LS-23 | `LIDER_PICK_*` | No está en el mazo (está en MANO) | Sin efecto; la de la mano no se mueve. |
| LS-30 | `LIDER_STEAL_GRAVEYARD` | Carta en el cementerio del oponente | Pasa a MANO del actor con `jugadorId = actor`. |
| LS-31 | `LIDER_STEAL_GRAVEYARD` | `req = null` o sin `targetCartaPartidaId` | 422. |
| LS-32…35 | `LIDER_STEAL_GRAVEYARD` | Carta propia / otra partida / no está en cementerio / inexistente | 422 / 422 / 422 / 404. |
| LS-40 | `LIDER_RESTORE_GRAVEYARD` | Carta del cementerio propio | A MANO propia. |
| LS-41 | `LIDER_RESTORE_GRAVEYARD` | Carta del cementerio rival | 422 "does not belong to the target player". |
| LS-50 | `LIDER_DISCARD_DRAW` | 2 ids válidos de la mano, mazo con cartas | Las 2 a CEMENTERIO, +1 en MANO (neto −1). |
| LS-51 | `LIDER_DISCARD_DRAW` | `descartarIds` null, vacío, 1 o 3 ids | 422 "exactly 2". |
| LS-52 | `LIDER_DISCARD_DRAW` | Un id que no está en la mano | 422 y **nada cambia** (la validación ocurre antes de mover cartas). |
| LS-53 | `LIDER_DISCARD_DRAW` | El mismo id dos veces `[5, 5]` | Documentar: hoy pasa la validación y llama a `usarInstantaneo` dos veces sobre la misma carta → la segunda lanza `IllegalStateException` (CEMENTERIO→CEMENTERIO) → 500. Esperado: 422. 🐞 |
| LS-54 | `LIDER_DISCARD_DRAW` | Mazo vacío | Descarta 2, no roba, sin error. |
| LS-60 | `LIDER_SCORCH_CAC` | Fila CAC enemiga ≥ 10 | Destruye la más fuerte no héroe de esa fila. |
| LS-61 | `LIDER_SCORCH_RANGED` | Ídem en DISTANCIA | — |
| LS-62 | `LIDER_SCORCH_*` | < 10 / solo héroes | Sin efecto. |
| LS-63 🐞 | `LIDER_SCORCH_*` | Héroe 10 + no héroe de fuerza 0 en la fila | Esperado: no destruye (como `procesarScorch`, que tiene el control `maxFuerza <= 0`). Hoy destruye la carta de fuerza 0. |
| LS-64 | `LIDER_SCORCH_*` | Empate en la fuerza máxima | Destruye todas las empatadas. |
| LS-70 | `LIDER_REVEAL_HAND` | Rival con 5 cartas en mano; actor J1 | `cartasReveladasJ1` tiene 3 ids, todos de la mano rival, sin repetir. |
| LS-71 | `LIDER_REVEAL_HAND` | Rival con 2 cartas | 2 ids. |
| LS-72 | `LIDER_REVEAL_HAND` | Rival sin mano | Cadena vacía `""`. |
| LS-73 | `LIDER_REVEAL_HAND` | Actor J2 | Se guarda en `cartasReveladasJ2`. |
| LS-80 | `LIDER_SHUFFLE_GRAVEYARDS` | Cementerios de ambos con cartas | Todas a MAZO de **su propio dueño**. |
| LS-81 | `LIDER_SHUFFLE_GRAVEYARDS` | Cementerios vacíos | Sin efecto. |
| LS-90 | Pasivas (`DOUBLE_CAC/RANGED/SIEGE/SPIES`, `HALF_WEATHER`) | `@ParameterizedTest` con las 5 | No mueven cartas ni lanzan error. El efecto se prueba en HC-14, HC-27 y HC-30. |

### 5.5 `PartidaServiceTest` — Nivel 2

`HabilidadService` mockeado salvo donde se indique (en los grupos de resolución y DTO se usa real), `LiderService` mockeado, `JugadorServiceClient` mockeado, máquina de estados real.

**`createPartida`**

| ID | Caso | Entonces |
|---|---|---|
| PS-C01 | Camino feliz | Estado `MULLIGAN`, ronda 0, 2 vidas cada uno, J1 = actor, `turnoJugadorId ∈ {J1, J2}`. |
| PS-C02 | Reparto | Por jugador: 10 en MANO y el resto en MAZO; ninguna `CartaPartida` es de tipo `LIDER`; una carta con `cantidad = 3` genera 3 instancias. |
| PS-C03 | Mazo con menos de 10 cartas (6) | 6 en MANO, 0 en MAZO, sin error. |
| PS-C04 | Contra sí mismo | 422 y no se guarda nada (`verify(partidaRepo, never()).save(any())`). |
| PS-C05…07 | Mazo propio inexistente / de otro jugador / inactivo | 404 / 404 (mismo mensaje) / 422. |
| PS-C08…10 | Mazo del oponente inexistente / no es del oponente / inactivo | 404 / 404 / 422. |
| PS-C11 | El actor tiene una partida activa | 409 "You already have an active match". |
| PS-C12 | El oponente tiene una partida activa | 409 "Opponent already has…". |
| PS-C13 | Orden de validaciones: mazo inválido **y** partida activa | Gana el error de mazo (las validaciones de mazo van primero). |
| PS-C14 | `findActiveByJugadorId` se llama con `EstadoPartida.TERMINADA` | `verify` del argumento (protege la semántica "distinto de"). |
| PS-C15 | Líder de J1 = `LIDER_CANCEL_LEADER` | `liderUsadoJugadorUno` y `…Dos` en `true`. |
| PS-C16 | Ídem con el de J2 | Ambos en `true`. |
| PS-C17 | Sin líder en algún mazo | No falla (usa `NINGUNA`). |
| PS-C18 | Con `Random` determinista (tras F0-3) | El turno inicial es el esperado para esa semilla. |
| PS-C19 | DTO devuelto | Vista de J1: `yo.mano` con 10 cartas, `oponente.mano = null`, `oponente.manoCount = 10`, `esMiTurno` coherente con el turno. |

**`getPartida`**

| ID | Caso | Entonces |
|---|---|---|
| PS-G01 | Participante J1 / J2 | DTO desde su perspectiva (`yo.jugadorId` = quien consulta). |
| PS-G02 | No participante | 404 "Match not found", el mismo mensaje que si no existiera. |
| PS-G03 | Partida inexistente | 404. |

**`mulligan`**

| ID | Caso | Entonces |
|---|---|---|
| PS-M01 | Lista vacía | Mano intacta; `jugadorXMulligan = true`; sigue en `MULLIGAN`. |
| PS-M02 | 2 cartas | Siguen 10 en MANO; las 2 devueltas están en MAZO **o** volvieron a salir; el total de cartas no cambia. |
| PS-M03 | 3 cartas | 422; nada cambia. |
| PS-M04 | Carta que no está en la mano | 422. |
| PS-M05 | El mismo id dos veces | La segunda vez ya no está en la mano → 422 (documentar si la primera queda aplicada: dentro de la transacción se revierte, pero en el test unitario **no hay rollback**, así que se comprueba solo la excepción). |
| PS-M06 | Segundo mulligan del mismo jugador | 409 "already completed". |
| PS-M07 | Partida `EN_CURSO` | 409 "not in mulligan phase". |
| PS-M08 | No participante | 404. |
| PS-M09 | Primer jugador termina | Sigue `MULLIGAN`, ronda 0. |
| PS-M10 | Segundo jugador termina | `EN_CURSO`, ronda 1. |
| PS-M11 | Mulligan con mazo vacío | Devuelve la carta y **la vuelve a robar** (la misma). |
| PS-M12 | Al pasar a `EN_CURSO`, J1 tiene `LIDER_DRAW_EXTRA` | `habilidadService.robarCartas(partida, J1, 1)`; `liderUsadoJugadorUno = true`. |
| PS-M13 | Ambos con `LIDER_DRAW_EXTRA` | Dos llamadas, ambos usados. |
| PS-M14 | `LIDER_DRAW_EXTRA` + el rival tiene `LIDER_CANCEL_LEADER` | **No** roba (ya estaba marcado como usado). |
| PS-M15 | No se exige turno | El jugador sin turno puede hacer mulligan. |
| PS-M16 🐞 | Body `{"cartaPartidaIds": null}` | Esperado: tratarlo como vacío o 400. Hoy `NullPointerException` → 500. |

**`jugarCarta`**

| ID | Caso | Entonces |
|---|---|---|
| PS-J01 | Unidad en su fila, el rival no pasó | MANO → CAMPO en la fila del catálogo; `procesarAlJugar` invocado; turno → rival. |
| PS-J02 | El rival ya pasó | El turno **sigue** en el actor. |
| PS-J03 | Era la última carta de la mano, el rival no pasó | `jugadorXPaso = true` (paso automático); turno → rival. |
| PS-J04 | Última carta y el rival ya pasó | Se resuelve la ronda en la misma llamada. |
| PS-J05 | Fuera de turno | 409 "It is not your turn". |
| PS-J06 | Partida en `MULLIGAN` / `TERMINADA` | 409 "not in progress". |
| PS-J07 | El actor ya pasó | 409. |
| PS-J08 | Carta inexistente | 404. |
| PS-J09 | Carta del rival / de otra partida | 422 "does not belong to you". |
| PS-J10 | Carta en MAZO / CAMPO / CEMENTERIO | 422 "not in your hand". |
| PS-J11 | `@ParameterizedTest` sobre tipos jugables: UNIDAD, CLIMA, ESPECIAL con `DECOY`, `CLIMA_LIMPIO`, `SCORCH`, `MARDROEME`, `CUERNO_DEL_COMANDANTE` | Aceptadas. |
| PS-J12 | ESPECIAL con `ESCUDO_IMPENETRABLE` ("Toque de Axii") | 422 (DT-04). |
| PS-J13 | Carta `LIDER` en mano (no debería existir) | 422. |
| PS-J14 | `AGIL` sin fila / en ASEDIO / en DISTANCIA | 422 / 422 / OK en DISTANCIA. |
| PS-J15 | Unidad con fila fija y `req.fila` distinta | Se ignora `req.fila`: va a la fila del catálogo. |
| PS-J16 | Cuerno sin fila / con `AGIL` | 422. |
| PS-J17 🐞 | Cuerno en DISTANCIA libre | Esperado: `esSlotLateral = true`, `filaEnCampo = DISTANCIA`. **Confirmado que hoy queda con `filaEnCampo = null`** (DT-21). |
| PS-J18 | Cuerno en una fila con slot ocupado (propio) | 422 "slot lateral occupied". |
| PS-J19 | Cuerno en una fila cuyo slot ocupa **el rival** | Permitido (el slot es por jugador). |
| PS-J20 | Decoy, Buen clima y Scorch especial | Entran a CAMPO con `filaEnCampo = null` antes de `procesarAlJugar` (luego el servicio de habilidades decide). |
| PS-J21 | `procesarAlJugar` lanza `ResponseStatusException` | Se propaga; `partidaRepo.save` no se llama. |
| PS-J22 | La partida termina en esta jugada | `jugadorClient.reportMatchResult(J1, J2, ganador, empate)` exactamente una vez. |
| PS-J23 | La partida no termina | `reportMatchResult` nunca se llama. |
| PS-J24 | `reportMatchResult` lanza excepción | El método devuelve el DTO igual (no se propaga). |

**`pasar`**

| ID | Caso | Entonces |
|---|---|---|
| PS-P01 | El rival no pasó | `paso = true`; turno → rival; sin resolución. |
| PS-P02 | El rival ya pasó | Se resuelve la ronda. |
| PS-P03…05 | Fuera de turno / ya pasó / no `EN_CURSO` | 409. |
| PS-P06 | Termina la partida | Notifica una vez (igual que PS-J22 a J24). |

**`usarLider`**

| ID | Caso | Entonces |
|---|---|---|
| PS-L01 | Camino feliz, el rival no pasó | `liderService.procesarLider` invocado; `liderUsadoX = true`; turno → rival. |
| PS-L02 | Líder ya usado | 409 y `procesarLider` **no** se invoca. |
| PS-L03 | Ya pasó / fuera de turno / no `EN_CURSO` | 409. |
| PS-L04 | `procesarLider` lanza 422 | Se propaga y el líder **no** queda marcado como usado. |
| PS-L05 | `req = null` | Se pasa `null` a `procesarLider` sin NPE. |
| PS-L06 | Tras usar el líder la mano queda vacía | Paso automático. |
| PS-L07 | Mano vacía y el rival ya pasó | Resolución de ronda. |
| PS-L08 | **Regresión DT-10:** la partida termina por `usar-lider` | `reportMatchResult` se llama exactamente una vez. |
| PS-L09 | El rival ya pasó y al actor le quedan cartas | Conserva el turno. |

**Resolución de ronda** (se dispara con `pasar` del segundo jugador; `HabilidadService` real)

| ID | Dado | Entonces |
|---|---|---|
| PS-R01 | J1 15 vs J2 10 | `Ronda{1, 15, 10, ganador J1}`; vidas J1 2, J2 1; turno J1; ronda 2. |
| PS-R02 | J1 10 vs J2 15 | Simétrico. |
| PS-R03 | Empate 10–10 | `Ronda.empate = true`; ambos pierden 1 vida; turno sorteado (con `Random` fijo, el esperado). |
| PS-R04 | Fin de ronda | Todas las cartas en CAMPO de ambos (incluidos clima, cuerno y decoy) a CEMENTERIO con fila `null`; MANO y MAZO intactos. |
| PS-R05 | Fin de ronda | `jugadorUnoPaso` y `jugadorDosPaso` = `false`. |
| PS-R06 | Tras la ronda 1 | Cada jugador roba 2 (`robarCartas(…, 2)` para J1 y J2). |
| PS-R07 | Tras la ronda 2 | Cada jugador roba 1. |
| PS-R08 | Mazo con 1 carta tras la ronda 1 | Roba 1, sin error. |
| PS-R09 | Puntajes con clima, cuerno y líder pasivo usado | Coinciden con `calcularFuerzaTotal` (comparar con HC). |
| PS-R10 | `LIDER_DOUBLE_SPIES` usado por J1 | Los espías de **ambos** campos se doblan. |
| PS-R11 | Clima en el campo de J1 | Afecta también a J2. |
| PS-R12 | Ronda empatada con espía de J2 en el campo de J1 | El espía suma para J1 (dueño actual). |

**Fin de partida**

| ID | Secuencia de rondas | Entonces |
|---|---|---|
| PS-F01 | J1 gana R1 y R2 | `TERMINADA` tras R2; `ganadorId = J1`; `finishedAt` no nulo; no se roba ni se avanza de ronda. |
| PS-F02 | J2 gana R1 y R2 | Ganador J2. |
| PS-F03 | J1 R1, J2 R2, J1 R3 | Ganador J1 en ronda 3. |
| PS-F04 | Empate R1, J1 R2 | Ganador J1 en ronda 2 (J2 llega a 0). |
| PS-F05 | Empate R1, empate R2 | `TERMINADA`, `empate = true`, `ganadorId = null`. |
| PS-F06 | J1 R1, J2 R2, empate R3 | Empate. |
| PS-F07 | La rama "ronda ≥ 3 con vidas > 0" | Con 2 vidas iniciales es inalcanzable jugando. Se prueba armando la `Partida` a mano en ronda 3 con **2 y 2 vidas** y haciendo que J1 gane la ronda: quedan 2 y 1, nadie en 0, y entra la rama de ronda 3 → gana J1 por tener más vidas. Variante: 2 y 2 con empate de ronda → 1 y 1 → empate de partida. Documenta FP-4. |
| PS-F08 | Acciones tras `TERMINADA` | `jugarCarta`, `pasar`, `usarLider` → 409; `mulligan` → 409; `getPartida` → OK. |

**Armado del DTO** (`HabilidadService` real)

| ID | Caso | Entonces |
|---|---|---|
| PS-D01 | Vista de J2 | `yo` = J2, `oponente` = J1; `rondas[].miPuntaje` = puntaje de J2. |
| PS-D02 | Ocultación | `oponente.mano = null`, `oponente.manoCount` correcto, `oponente.cementerio` visible. |
| PS-D03 | `cartasReveladas` con `LIDER_REVEAL_HAND` usado por el que mira | Aparecen en `oponente.cartasReveladas`; las que el rival ya jugó no aparecen. |
| PS-D04 | Sin cartas reveladas | `oponente.cartasReveladas = null`; `yo.cartasReveladas = null` siempre. |
| PS-D05 | `cartasReveladasJ1 = "3, 5,"` (espacios y coma final) | Se parsea bien. |
| PS-D06 | Slot lateral ocupado | Aparece en `tablero.slotLateralX`, no en la lista de unidades. |
| PS-D07 | `climaEnCampo` | Incluye los climas de ambos campos. |
| PS-D08 🐞 | `LIDER_DOUBLE_SPIES` activo con espías en el campo | Esperado: `yo.fuerzaTotal` igual al puntaje con que se resolverá la ronda. Hoy `buildTableroDTO` llama a `calcularFilaPublica` con `dobleEspias = false`, así que **el tablero muestra menos fuerza de la que cuenta la resolución**. |
| PS-D09 | Líder sin asignar | `lider = null`, sin NPE. |
| PS-D10 | `esMiTurno` | `true` solo para quien tiene el turno. |

**Sobre DT-15 (líder leído del mazo en vivo):** se agrega PS-X01 🐞. Dado una partida `EN_CURSO`, si se cambia `mazoJugadorUno.lider` entre dos acciones, el esperado es que `resolverRonda` use el líder original. Hoy usa el nuevo.

### 5.6 `PartidaControllerTest` — Nivel 3 (`@WebMvcTest`)

Configuración: `@WebMvcTest(PartidaController.class)`, `@Import(SecurityConfig.class)`, `@MockitoBean PartidaService`, `@MockitoBean ActorResolver`, `@MockitoBean JwtDecoder`. En Spring Boot 3.5 se usa `@MockitoBean`; `@MockBean` está deprecado. Las requests llevan `.with(jwt())`.

| ID | Caso | Entonces |
|---|---|---|
| PC-01 | `POST /ingame/v1/partidas` válido | 201; body `GenericResponseDTO` con `status = 201`, `serviceOrigin = "ingame-service"`; el servicio recibe el `userId` del `ActorResolver`. |
| PC-02 | `POST` sin `oponenteId` / `mazoId` / `mazoOponenteId` | 400 por `@Valid`. **Verificar el código real:** el handler no maneja `MethodArgumentNotValidException`, así que podría salir 500. Si es 500, registrarlo como bug. |
| PC-03 | `GET /{id}` | 200. |
| PC-04 | `GET /abc` | 400 (`MethodArgumentTypeMismatchException` manejado). |
| PC-05 | `POST /{id}/mulligan` con `{}` | 200; el servicio recibe una lista vacía. |
| PC-06 | `POST /{id}/jugar-carta` sin `cartaPartidaId` | 400 o 500 (igual que PC-02). |
| PC-07 | `POST /{id}/jugar-carta` con `fila: "INVALIDA"` | Documentar el código real (body no legible → hoy probablemente 500). |
| PC-08 | `POST /{id}/pasar` sin body | 200. |
| PC-09 | `POST /{id}/usar-lider` sin body | 200; el servicio recibe `null`. |
| PC-10 | El servicio lanza `ResponseStatusException(409, "It is not your turn")` | 409; `ErrorDTO.status = 409`, `message` igual al motivo. |
| PC-11 | El servicio lanza `IllegalStateException` (transición inválida) | 500 "Internal server error" (documenta E8). |
| PC-12 | El servicio lanza `DataIntegrityViolationException` | 409 "Data integrity violation". |
| PC-13 | Sin JWT | 401. |
| PC-14 | El userId del body **no** se usa | Un JSON con `"jugadorId"` extra no cambia el actor (el servicio recibe el del `ActorResolver`). |

### 5.7 `JugadorServiceClientTest` — Nivel 2

| ID | Caso | Entonces |
|---|---|---|
| JC-01 | Llamada | `invoker.exchange(POST, "http://localhost:8082/api/v1/players/match-result", body, Map.of(), …)`; body con `jugadorUnoId`, `jugadorDosId`, `ganadorId`, `empate` (capturar con `ArgumentCaptor`). |
| JC-02 | Respuesta con `ok` no nulo | No lanza. |
| JC-03 | Respuesta 4xx/5xx con `ErrorDTO` | Lanza lo que devuelva `errorMapper.toException(name, url, status, error)`. |
| JC-04 🐞 | **Respuesta 204 de `jugador-service`** (`ServiceCallResponse(204, null, null)`, que es lo que arma `GenericRestInvokerImpl` para un `NO_CONTENT`) | Esperado: no lanzar. Hoy `isOk()` da `false` porque `ok == null` y **lanza aunque la actualización haya funcionado**, así que en producción cada partida terminada escribe el WARN "Failed to update player stats". Ver DT-18. |

### 5.8 BFF — `IngameServiceClientPartidaTest` (Nivel 2) y `PartidaGatewayControllerTest` (Nivel 3)

| ID | Caso | Entonces |
|---|---|---|
| BF-01 | `@ParameterizedTest` sobre `getPartida`, `mulligan`, `jugarCarta`, `pasar`, `usarLider` | URL = `baseUrl + partidasUrl + "/{id}" + sufijo` y método HTTP correctos. |
| BF-02 | Respuesta OK | Devuelve el `GenericResponseDTO` tal cual. |
| BF-03 | Respuesta 409 de ingame | Lanza `InternalService4xxErrorException` vía `errorMapper`. |
| BF-04 | Error de transporte (503 sintético) | Lanza `InternalService5xxErrorException`. |
| BF-05 | `PartidaGatewayController`: las 5 rutas `/api/v1/partidas/**` | Delegan en el cliente con el id y el body recibidos. |
| BF-06 | `POST /api/v1/partidas` | **404 o 405**: la creación ya no está expuesta en el BFF (protege la decisión D7 del documento del ciclo). |
| BF-07 | El cliente lanza `InternalService4xxErrorException` con un `ErrorDTO` 409 | El BFF responde 409 con ese `ErrorDTO`. |
| BF-08 | Sin JWT | 401. |

### 5.9 Escenarios completos — Nivel 4 (`PartidaEscenariosTest`)

Servicios reales (`PartidaService`, `HabilidadService`, `LiderService`, máquina de estados), `MesaEnMemoria`, `Random` con semilla fija, `JugadorServiceClient` mockeado. Cada test juega una partida completa llamando solo a los métodos públicos, como lo haría el BFF, y al final comprueba invariantes.

**Invariantes que se verifican después de cada acción** (helper `assertInvariantes(partida)`):
1. El total de `CartaPartida` por partida no cambia (salvo los espías, que cambian de dueño, no de cantidad).
2. Ninguna carta en CAMPO tiene `filaEnCampo = null`, excepto el caso documentado de HA-71.
3. Ninguna carta fuera de CAMPO tiene `filaEnCampo` distinta de `null` (salvo los casos SM-08).
4. Vidas entre 0 y 2; `rondaActual` entre 0 y 3.
5. Si `TERMINADA`: `finishedAt != null` y (`ganadorId != null` XOR `empate`).

| ID | Escenario | Comprueba |
|---|---|---|
| ES-01 | Partida 2–0 solo con unidades | Ganador, 2 rondas, robo de 2 cartas, notificación única. |
| ES-02 | 1–1 y tercera ronda | Robo de 2 y luego 1; turno al ganador de cada ronda. |
| ES-03 | Dos empates | Empate de partida, notificación con `empate = true`. |
| ES-04 | Clima de un jugador perjudica al otro, Buen clima lo limpia | Puntajes antes y después. |
| ES-05 | Espía + `LIDER_DOUBLE_SPIES` | Puntaje de la resolución (y PS-D08 en el DTO). |
| ES-06 | Médico revive una unidad destruida por Scorch | Cadena de zonas CAMPO → CEMENTERIO → CAMPO. |
| ES-07 | Muster + Scorch en la misma ronda | Destruye todas las copias empatadas. |
| ES-08 | Mardroeme después del Berserker y Berserker después del Mardroeme | Ambos órdenes transforman. |
| ES-09 | `LIDER_CANCEL_LEADER` frente a `LIDER_DRAW_EXTRA` | Ninguno roba extra; `usar-lider` → 409 para ambos. |
| ES-10 | `LIDER_SHUFFLE_GRAVEYARDS` en la ronda 2 | Los cementerios vuelven a los mazos y se pueden robar en la ronda 3. |
| ES-11 | Partida que termina por `usar-lider` | Regresión DT-10 en un flujo completo. |
| ES-12 | Un jugador se queda sin cartas en mano y en mazo | Paso automático, la partida termina sin errores. |

---

## 6. Tests que hoy deberían fallar (`@Tag("bug-conocido")`)

| Test | Hallazgo | DT |
|---|---|---|
| SM-09 ✔ **arreglado** | Carta con zona `null` → `NullPointerException` en la máquina de estados. | DT-19 |
| HA-40 ✔ **arreglado** | MUSTER con copias en el mazo lanzaba `IllegalStateException` (MAZO → CAMPO no está permitido). Corregido pasando por MANO; el test quedó como regresión. | DT-20 |
| LS-53 ✔ **arreglado** | `LIDER_DISCARD_DRAW` con el mismo id dos veces → `IllegalStateException` (500). | DT-19 |
| LS-63 ✔ **arreglado** | El Scorch de líder destruye una carta de fuerza 0. | DT-19 |
| PS-J17 ✔ **arreglado** | Cuerno y Mardroeme como slot lateral quedaban con `filaEnCampo = null` (sin efecto). Corregido usando la fila del request; regresión en PS-J17 a J17d. | DT-21 |
| PS-D08 ✔ **arreglado** | Con `LIDER_DOUBLE_SPIES`, el tablero del DTO muestra menos fuerza que la resolución. | DT-19 |
| PS-M16 ✔ **arreglado** | Mulligan con `cartaPartidaIds: null` → `NullPointerException`. | DT-19 |
| PS-X01 ✔ **arreglado** | El líder se leía del mazo en vivo durante la partida. Ahora se copia a la partida al crearla; regresión PS-X01 a X03, PS-C20, LS-03. | DT-15 |
| HA-31 ✔ **arreglado** | Revivir un Berserker transformado no resetea `transformado`, contra lo que dice AbilityRules. | DT-19 |
| HA-56, HA-57, HA-71 ✔ **arreglado** | Señuelo sobre clima o slot lateral; Scorch especial sin efecto queda en CAMPO. | DT-19 |
| JC-04 ✔ **arreglado** | Un 204 de `match-result` se trataba como error (WARN falso en cada partida). Corregido en el cliente; regresión JC-04 y JC-05. | DT-18 |
| BF-06 ✔ **arreglado** | `POST /api/v1/partidas` en el BFF responde 500 en lugar de 404: el `@ExceptionHandler(Exception.class)` captura el "recurso no encontrado". Probablemente afecta a cualquier ruta inexistente bajo `/api/**` (no probado). | DT-19 |
| PC-02, PC-06, PC-07 ✔ **arreglado** | Errores de validación (`@Valid`) y de body ilegible (enum inválido) devuelven 500 en lugar de 400: el handler no maneja `MethodArgumentNotValidException` ni `HttpMessageNotReadableException`. | DT-19 |

Estos hallazgos salen de leer el código; los tests son la forma de confirmarlos. Si alguno pasa, se quita la marca y se corrige este documento.

---

## 7. Opcional: `@DataJpaTest` para `PartidaRepository`

`findActiveByJugadorId` es JPQL propio; Mockito no lo prueba. Si se acepta agregar H2 (scope `test`):

| ID | Caso | Entonces |
|---|---|---|
| DJ-01 | Partidas en `MULLIGAN`, `EN_CURSO` y `TERMINADA` del jugador | Devuelve las 2 no terminadas. |
| DJ-02 | El jugador como J2 | También la encuentra. |
| DJ-03 | Partida de otros jugadores | No aparece. |

---

## 8. Cobertura objetivo

| Clase | Líneas | Ramas |
|---|:---:|:---:|
| `CartaPartidaStateMachine` | 100 % | 100 % |
| `HabilidadService` | ≥ 95 % | ≥ 90 % |
| `LiderService` | ≥ 95 % | ≥ 90 % |
| `PartidaService` | ≥ 90 % | ≥ 85 % (las validaciones, 100 %) |
| `PartidaController`, `JugadorServiceClient` | 100 % | — |

La cobertura es un control, no el objetivo: un 100 % sin las tablas de §5 no prueba las reglas.

---

## 9. Orden de implementación

| Paso | Contenido | Tests aprox. | Depende de |
|---|---|:---:|---|
| 1 | Fase 0 (F0-1 a F0-3) | — | — |
| 2 | `PartidaFixtures` y `MesaEnMemoria` | — | 1 |
| 3 | §5.1 máquina de estados | 20 | 2 |
| 4 | §5.2 cálculos | 40 | 2 |
| 5 | §5.3 habilidades al jugar | 45 | 2 |
| 6 | §5.4 líderes | 40 | 4 |
| 7 | §5.5 `PartidaService` | 95 | 3, 5 |
| 8 | §5.6 y §5.7 controller y cliente | 18 | 1 (F0-2) |
| 9 | §5.8 BFF | 12 | F0-2 en el BFF |
| 10 | §5.9 escenarios | 12 | 7 |
| 11 | Registrar DT-19, decidir qué bugs se arreglan | — | 10 |

Total estimado: **unos 280 tests**, muchos de ellos parametrizados.

**Comandos:**

```bash
cd ingame-service
mvn test                                         # todo
mvn test -Dtest=PartidaServiceTest               # una clase
mvn test -Dtest='PartidaServiceTest$JugarCarta*' # un @Nested
mvn test -Dgroups=bug-conocido -DexcludedGroups=ninguno   # solo los tests de bugs pendientes (deben fallar)
```

`pom.xml` define `<excludedGroups>bug-conocido</excludedGroups>`, así que `mvn test` los excluye por defecto y el build queda en verde. Para incluirlos se pisa la propiedad con cualquier valor que no sea un tag usado (`-DexcludedGroups=ninguno`).

---

## 10. Notas de la implementación

Lo que se aprendió al escribir los tests y conviene saber antes de agregar más:

| Tema | Detalle |
|---|---|
| Archivos | `ingame-service/src/test/java/.../support/` (`PartidaFixtures`, `MesaEnMemoria`, `GameAsserts`); un `*Test` por clase de producción en `service/`, `controller/`, `client/`; `PartidaEscenariosTest` para §5.9. En el BFF: `client/IngameServiceClientPartidaTest`, `controller/PartidaGatewayControllerTest`. |
| `toString` circular | `Partida` y `CartaPartida` usan `@Data` y se referencian entre sí: si una aserción falla e intenta imprimir una lista de cartas, el test termina en `StackOverflowError` y esconde el error real. Comparar ids o tamaños (`.size()`, `extracting(CartaPartida::getId)`) en vez de las entidades. |
| `mesa.en(jugador, zona)` | No filtra por partida. Si el test tiene más de una partida (p. ej. campos de un `@Nested` más la del test), usar `mesa.en(partida, jugador, zona)`. |
| `partida.getCartas()` | `createPartida` no agrega las cartas a esa colección (en producción JPA la recarga en la request siguiente). Buen clima, limpiar clima y barajar cementerios la leen: en tests que reutilizan la misma instancia, poblarla a mano (ver `PartidaEscenariosTest.empezar`). |
| Nombres de métodos | Un método de test con el mismo nombre que un método estático importado de `PartidaFixtures` (`heroe()`, `tormentaSkellige()`) lo tapa y no compila. |
| `@WebMvcTest` en el BFF | `GwentMsApplication` importa `CommonsCommunicationAutoConfig`, que también se aplica al slice: el test necesita `@ImportAutoConfiguration(RestClientAutoConfiguration.class)`. |
| `HabilidadService` en `PartidaServiceTest` | Es real dentro de un `spy`: permite `verify` y `doNothing()` sin perder los cálculos verdaderos. |
| `@DataJpaTest` con H2 | Las entidades usan `columnDefinition` de MySQL (`tinyint(1) not null default 0`) que H2 estándar rechaza. Usar H2 en modo MySQL y `@AutoConfigureTestDatabase(replace = NONE)`, como en `RepositoriosJpaTest`. |
| OneDrive | El repo se sincroniza mientras Maven compila: si aparece un `NoClassDefFound` sin sentido, `mvn clean test`. |
