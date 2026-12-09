# GestorIA by MASTER S — Fase 1

**Estado:** Fase 1 terminada. App Kotlin nativa instalable: agenda con licencia,
sin IA todavía. La IA local (llama.cpp + modelo GGUF) llega en la Fase 2.

Reemplaza por completo la versión vieja de Capacitor (Gestor Rojo): ese código
se borró de esta rama por decisión de MASTER S.

## Qué hace la Fase 1

- **Licencia offline, mismo esquema que préstamos-app:** cada teléfono tiene un
  código de equipo (XXXX-XXXX). MASTER S genera la clave con su
  `generador-licencias.py` y la app la valida en el propio teléfono, sin
  internet. Sin clave válida la app no abre la agenda.
- **Agenda:** listas Contactos, Clientes, Proveedores y Pacientes (ya vienen
  creadas) + listas personalizadas con nombre y tipo libres. Alta, edición y
  borrado de contactos: nombre, apellidos, teléfono, WhatsApp, email,
  dirección, ubicación, notas.
- **Búsqueda rápida** por nombre, teléfono, email, notas y dirección
  (índice de texto completo, Room FTS).
- **Lista privada con contraseña:** sus contactos se guardan cifrados campo
  por campo con AES-256-GCM (la clave se deriva de la contraseña con
  PBKDF2-HMAC-SHA256, 100.000 iteraciones). La contraseña nunca se guarda;
  si se olvida, esos datos no se pueden recuperar. La lista se bloquea sola
  a los 5 minutos de desbloqueada. Los contactos privados nunca entran en
  la búsqueda general.
- **Chequeo del equipo real:** RAM total y libre, almacenamiento libre,
  núcleos de CPU, arquitectura y modelo de CPU, leídos del teléfono en el
  momento. También dice qué modelo de IA le conviene a ese equipo según
  su RAM (la descarga llega en la Fase 2).
- **Base de datos local Room (SQLite)**, todo offline, en español.

## La clave secreta de licencia (IMPORTANTE)

La app valida la clave con HMAC-SHA256 usando una clave secreta. Esa clave
**NUNCA va en el repo**. MASTER S la pone:

**Para compilar en su Pad (local):** en el archivo `local.properties` en la
raíz del proyecto, una línea:

```text
gestoriaLicenseSecret=LA_CLAVE_QUE_USA_TU_GENERADOR
```

con el **mismo valor** que usa su `generador-licencias.py`. Así las claves
que genera con su generador sirven en GestorIA.

**Para compilar en GitHub Actions:** en el repo, Settings → Secrets and
variables → Actions → New repository secret, nombre
`GESTORIA_LICENSE_SECRET`, valor el mismo de su generador.

Sin esa clave el build se detiene y dice cómo ponerla. Nunca subas la clave
al repo, ni en capturas, ni en este README.

## Cómo compilar (sin PC, con GitHub Actions)

1. Sube el código a la rama `gestoria-kotlin-fase1`.
2. En GitHub: Actions → **Build GestorIA APK** → Run workflow
   (también corre solo al hacer push a esa rama).
3. Cuando termina, baja el APK en Artifacts: **gestoria-fase1-APK**
   (`app-debug.apk`). Instálalo en el teléfono.

## Qué queda pendiente (Fase 2 en adelante)

- **Fase 2:** integrar llama.cpp (Opción A oficial; plan B el AAR
  `llama-android`), descarga del GGUF desde Hugging Face con progreso real,
  pausa/reanudación y verificación SHA-256, sugerencia automática de modelo
  y carga real del modelo.
- **Fase 3:** chat con el modelo siempre al frente + búsqueda de datos de
  la agenda como contexto (RAG local, sin inventar datos).
- **Fase 4:** respaldo cifrado exportable por email/WhatsApp + scanner con
  cámara y OCR que prellena el formulario.
- La app de automatización para pensiones (prueba de vida) es otro proyecto,
  en otra app, no va aquí.
