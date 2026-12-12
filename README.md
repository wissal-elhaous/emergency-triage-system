# Hospital Emergency Department Management System

A client-server application in **Java 17**, built without frameworks, that runs a hospital emergency department:
admission, five-level triage (inspired by the Manchester Triage System), priority-based waiting queue,
care by several doctors organised into care pathways, medical records, statistics and a log of every action.

Project by **Wissal EL HAOUS** and **Aya BARCHAH**, supervised by **Mr. Abdellah EZZATI**,
*Java and JEE Programming* course, ESM6ISS – Mohammed VI University of Sciences and Health (UM6SS), Casablanca,
academic year 2026-2027.

> All people and patients in the demo data are fictional.

## Tech stack

Java 17 · JDBC + SQLite (xerial driver) · TCP sockets · JDK HTTP server (`com.sun.net.httpserver`)
· HTML / CSS / JavaScript without frameworks · JavaFX · Swing · JUnit 5 (181 tests) · Maven.

## Requirements

- JDK 17 or later
- Maven 3.8 or later (or the one bundled with IntelliJ IDEA)

## Commands

| Action | Command |
| --- | --- |
| Compile and run the tests | `mvn test` |
| Start the application with its launcher window (one button per workstation) | `mvn compile exec:java -Dexec.mainClass=com.urgences.serveur.Lanceur` |
| Start the server in console mode (TCP 5151 + web 8095) | `mvn compile exec:java -Dexec.args="5151 urgences.db 8095"` |
| Open the web interface | http://localhost:8095/ |
| Waiting-room display (anonymous) | http://localhost:8095/affichage |
| Start the JavaFX client | `mvn javafx:run` |
| Load simulation (server running) | `mvn compile exec:java -Dexec.mainClass=com.urgences.simulation.SimulationMain -Dexec.args="--infirmier ioa:PASSWORD --medecin doc:PASSWORD --arrivees 30 --acceleration 60 --duree 60"` |

### Environment variables (console mode)

| Variable | Effect |
| --- | --- |
| `URGENCES_ADMIN_MDP` | Password of the `admin` account created on first launch (otherwise asked in the console) |
| `URGENCES_DONNEES_DEMO=1` | Fills a new database with the demo data (10 accounts, 14 fictional patients) |
| `URGENCES_HTTPS` | Path to a PKCS12 certificate: the web interface switches to HTTPS (a self-signed certificate is generated if it does not exist) |

The `Lanceur` window stores the database in `~/Urgences-donnees/urgences.db` and creates the demo data
on first launch. Accounts: `admin` / `Admin2026`, then `accueil`, `accueil2`, `ioa`, `ioa2`, `ioa3`,
`doc`, `doc2`, `doc3`, `doc4` (passwords in `DonneesDemonstration.java`). These demo passwords are for
local testing only.

## Features

- **Four roles**: reception (identity, national ID, health insurance coverage), triage nurse
  (vital signs, triage decision aid, level and care pathway), doctor (call next patient, medical record,
  notes, diagnosis, CCMU classification, discharge destination) and administration (statistics, audit log,
  accounts, doctors' care pathways, room reservation).
- **Order of care (business rule RG07)**: a red (level 1) patient goes first; then the closest deadline
  (arrival time + maximum delay for the level); on a tie, the first to arrive. No starvation.
- **Care pathways**: general medicine, trauma, paediatrics, fast track. A doctor first receives red patients,
  then the most urgent patient in their pathways, otherwise they back up the rest of the department.
  A doctor with no pathway covers all of them. A treatment room can be reserved for one pathway.
- **Concurrency**: lock on the queue, room allocation arbitrated by the database
  (`UPDATE ... WHERE libre = 1`), each action and its log entry written in the same transaction.
- **Security**: hashed passwords (PBKDF2-HMAC-SHA256, random salt), sessions expiring after
  30 minutes, permissions checked server-side, medical record restricted to clinical staff, optional HTTPS.
- **Real time**: every screen updates without reloading (Server-Sent Events).
- **Migration**: a database created by an earlier version (schema 2 or 3) is upgraded
  automatically to schema 4.

## Code organisation (`src/main/java/com/urgences`)

| Package | Content |
| --- | --- |
| `modele` | Patient, Passage (visit), Box (treatment room), Utilisateur (user) and its subclasses, enums |
| `triage` | FileTriage (indexed binary heap), ComparateurUrgence, AideAuTri, ChoixParFiliere |
| `evenement` | Observer pattern: broadcaster and observers |
| `dao` | BaseDeDonnees (connections, transactions) and JDBC DAOs |
| `service` | Triage, room allocation, authentication, statistics |
| `protocole` | Format of the messages exchanged over the network |
| `serveur` | Multi-client TCP server, command processor, `Lanceur` window, demo data |
| `client` | JavaFX interface |
| `web` | HTTP gateway (`com.sun.net.httpserver`, included in the JDK): JSON API, sessions, Server-Sent Events |
| `simulation` | Patient arrival generator for load testing |

The web interface (HTML, CSS, JavaScript without frameworks) is in `src/main/resources/web`.
Fonts: Inter and Barlow Condensed (SIL Open Font License, files `fonts/OFL-*.txt`), hosted locally.

The database schema is in `src/main/resources/db/schema.sql`.
Diagrams (classes, database, patient flow) are in `docs/` in Mermaid format,
and as images in `docs/png/`. Screenshots are in `docs/captures/`.

The source code identifiers and the user interface are in French.
