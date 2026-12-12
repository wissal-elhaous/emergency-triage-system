-- =====================================================================
--  Système de gestion des urgences hospitalières — schéma SQLite
--  Version 2 : accueil administratif et dossier médical
-- =====================================================================
--  Conventions :
--   * Les dates sont stockées en TEXT au format ISO-8601
--     ('2026-11-15T17:30:00'), car SQLite n'a pas de type date.
--   * Les booléens sont des INTEGER (0 = faux, 1 = vrai).
--   * PRAGMA foreign_keys doit être activé à CHAQUE connexion JDBC
--     (SQLite le désactive par défaut).
-- =====================================================================

PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;   -- lectures possibles pendant une écriture

-- ---------------------------------------------------------------------
-- Utilisateurs de l'application (agents d'accueil, infirmiers, médecins,
-- administrateurs)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS utilisateur (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    login         TEXT    NOT NULL UNIQUE,
    hash_mdp      TEXT    NOT NULL,              -- PBKDF2, encodé en Base64
    sel           TEXT    NOT NULL,              -- sel aléatoire, Base64
    nom           TEXT    NOT NULL,
    prenom        TEXT    NOT NULL,
    role          TEXT    NOT NULL
                  CHECK (role IN ('AGENT_ACCUEIL', 'INFIRMIER', 'MEDECIN', 'ADMIN')),
    actif         INTEGER NOT NULL DEFAULT 1 CHECK (actif IN (0, 1))
);

-- ---------------------------------------------------------------------
-- Patients : identité et dossier permanent, communs à toutes les venues
--
-- Partie administrative (saisie par l'agent d'accueil) et partie médicale
-- (antécédents, allergies, traitements : soignants seulement).
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS patient (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    nom                 TEXT NOT NULL,
    prenom              TEXT NOT NULL,
    date_naissance      TEXT,                    -- 'AAAA-MM-JJ'
    sexe                TEXT CHECK (sexe IN ('F', 'M', 'X')),
    telephone           TEXT,

    -- Administratif
    cin                 TEXT UNIQUE,             -- carte d'identité nationale
    adresse             TEXT,
    contact_nom         TEXT,                    -- personne à prévenir
    contact_telephone   TEXT,
    couverture          TEXT CHECK (couverture IN ('AMO_CNSS', 'AMO_TNS', 'AMO_CNOPS',
                            'AMO_TADAMON', 'AMO_ACHAMIL', 'ASSURANCE_PRIVEE', 'AUCUNE')),
    numero_couverture   TEXT,                    -- numéro d'immatriculation

    -- Médical
    groupe_sanguin      TEXT CHECK (groupe_sanguin IN ('A+', 'A-', 'B+', 'B-',
                            'AB+', 'AB-', 'O+', 'O-')),
    allergies           TEXT,
    antecedents         TEXT,
    traitements         TEXT
);

-- ---------------------------------------------------------------------
-- Boxes de soins
-- Invariant : un box libre n'a pas de passage, un box occupé en a un.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS box (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    nom         TEXT    NOT NULL UNIQUE,
    libre       INTEGER NOT NULL DEFAULT 1 CHECK (libre IN (0, 1)),
    passage_id  INTEGER UNIQUE REFERENCES passage(id),
    filiere     TEXT    REFERENCES filiere(code),   -- NULL : box partagé par toutes les filières
    CHECK ((libre = 1 AND passage_id IS NULL)
        OR (libre = 0 AND passage_id IS NOT NULL))
);

-- ---------------------------------------------------------------------
-- Passage : UNE venue d'un patient aux urgences
-- (un même patient peut avoir plusieurs passages dans l'année)
--
-- Cycle de vie du statut :
--   ATTENTE_TRI -> EN_ATTENTE -> EN_SOINS -> TERMINE
-- ---------------------------------------------------------------------
-- ---------------------------------------------------------------------
-- Filières de soins : chaque patient trié est orienté vers une filière,
-- chaque médecin travaille dans une ou plusieurs filières.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS filiere (
    code     TEXT PRIMARY KEY,
    libelle  TEXT    NOT NULL,
    ordre    INTEGER NOT NULL
);

INSERT OR IGNORE INTO filiere(code, libelle, ordre) VALUES
    ('MEDECINE', 'Médecine', 1),
    ('TRAUMATOLOGIE', 'Traumatologie', 2),
    ('PEDIATRIE', 'Pédiatrie', 3),
    ('CIRCUIT_COURT', 'Circuit court', 4);

-- Filières d'un médecin (aucune ligne = médecin polyvalent)
CREATE TABLE IF NOT EXISTS medecin_filiere (
    utilisateur_id  INTEGER NOT NULL REFERENCES utilisateur(id),
    filiere         TEXT    NOT NULL REFERENCES filiere(code),
    PRIMARY KEY (utilisateur_id, filiere)
);

CREATE TABLE IF NOT EXISTS passage (
    id                    INTEGER PRIMARY KEY AUTOINCREMENT,
    patient_id            INTEGER NOT NULL REFERENCES patient(id),
    motif                 TEXT    NOT NULL,      -- motif de recours
    date_arrivee          TEXT    NOT NULL,
    mode_arrivee          TEXT    CHECK (mode_arrivee IN ('MOYENS_PERSONNELS', 'AMBULANCE',
                                  'SAMU', 'PROTECTION_CIVILE', 'FORCES_ORDRE')),
    enregistre_par        INTEGER REFERENCES utilisateur(id),
    statut                TEXT    NOT NULL DEFAULT 'ATTENTE_TRI'
                          CHECK (statut IN ('ATTENTE_TRI', 'EN_ATTENTE',
                                            'EN_SOINS', 'TERMINE')),

    -- Triage (rempli par l'IOA)
    niveau_tri            INTEGER CHECK (niveau_tri BETWEEN 1 AND 5),
    echeance              TEXT,                  -- arrivée + délai du niveau
    infirmier_id          INTEGER REFERENCES utilisateur(id),
    filiere               TEXT    REFERENCES filiere(code),  -- choisie au tri

    -- Prise en charge médicale
    medecin_id            INTEGER REFERENCES utilisateur(id),
    date_prise_en_charge  TEXT,

    -- Clôture (remplie par le médecin)
    ccmu                  TEXT CHECK (ccmu IN ('1','2','3','4','5','P','D')),
    diagnostic            TEXT,
    orientation           TEXT CHECK (orientation IN ('DOMICILE',
                                'HOSPITALISATION', 'TRANSFERT',
                                'SORTIE_CONTRE_AVIS')),
    date_sortie           TEXT,

    -- Cohérence entre le statut et les champs remplis
    CHECK (statut = 'ATTENTE_TRI' OR (niveau_tri IS NOT NULL AND echeance IS NOT NULL)),
    CHECK (statut = 'ATTENTE_TRI' OR filiere IS NOT NULL),
    CHECK (statut NOT IN ('EN_SOINS', 'TERMINE') OR medecin_id IS NOT NULL),
    CHECK (statut <> 'TERMINE' OR date_sortie IS NOT NULL)
);

-- ---------------------------------------------------------------------
-- Historique du triage : chaque évaluation et réévaluation
-- (permet de tracer une aggravation en salle d'attente)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS evaluation_tri (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    passage_id    INTEGER NOT NULL REFERENCES passage(id),
    infirmier_id  INTEGER NOT NULL REFERENCES utilisateur(id),
    niveau_tri    INTEGER NOT NULL CHECK (niveau_tri BETWEEN 1 AND 5),
    date_eval     TEXT    NOT NULL,
    commentaire   TEXT,

    -- Constantes relevées par l'IOA (toutes facultatives)
    ta_systolique  INTEGER CHECK (ta_systolique BETWEEN 40 AND 300),   -- mmHg
    ta_diastolique INTEGER CHECK (ta_diastolique BETWEEN 20 AND 200),  -- mmHg
    frequence_cardiaque INTEGER CHECK (frequence_cardiaque BETWEEN 20 AND 250),
    frequence_respiratoire INTEGER CHECK (frequence_respiratoire BETWEEN 4 AND 80),
    saturation     INTEGER CHECK (saturation BETWEEN 50 AND 100),     -- SpO2 %
    temperature    REAL    CHECK (temperature BETWEEN 30 AND 45),     -- °C
    douleur        INTEGER CHECK (douleur BETWEEN 0 AND 10),          -- EVA
    glasgow        INTEGER CHECK (glasgow BETWEEN 3 AND 15),
    glycemie       REAL    CHECK (glycemie BETWEEN 0.2 AND 6)         -- g/L
);

-- ---------------------------------------------------------------------
-- Observations médicales d'un passage (examen, conduite à tenir...)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS observation (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    passage_id  INTEGER NOT NULL REFERENCES passage(id),
    medecin_id  INTEGER NOT NULL REFERENCES utilisateur(id),
    date_obs    TEXT    NOT NULL,
    texte       TEXT    NOT NULL CHECK (length(texte) > 0)
);

-- ---------------------------------------------------------------------
-- Journal des actions (écrit dans la MÊME transaction que l'action)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS journal (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    date_action     TEXT    NOT NULL,
    utilisateur_id  INTEGER REFERENCES utilisateur(id),  -- NULL = système
    action          TEXT    NOT NULL,            -- ex. 'TRIER', 'AFFECTER_BOX'
    details         TEXT
);

-- ---------------------------------------------------------------------
-- Index pour les requêtes fréquentes
-- ---------------------------------------------------------------------
CREATE INDEX IF NOT EXISTS idx_passage_statut   ON passage(statut);
CREATE INDEX IF NOT EXISTS idx_passage_patient  ON passage(patient_id);
CREATE INDEX IF NOT EXISTS idx_passage_medecin  ON passage(medecin_id);
CREATE INDEX IF NOT EXISTS idx_eval_passage     ON evaluation_tri(passage_id);
CREATE INDEX IF NOT EXISTS idx_journal_date     ON journal(date_action);
CREATE INDEX IF NOT EXISTS idx_obs_passage      ON observation(passage_id);
CREATE INDEX IF NOT EXISTS idx_patient_nom      ON patient(nom);

-- ---------------------------------------------------------------------
-- Vue : médecins disponibles (actifs et sans patient en soins)
-- ---------------------------------------------------------------------
CREATE VIEW IF NOT EXISTS medecin_disponible AS
SELECT u.*
FROM utilisateur u
WHERE u.role = 'MEDECIN'
  AND u.actif = 1
  AND NOT EXISTS (SELECT 1 FROM passage p
                  WHERE p.medecin_id = u.id AND p.statut = 'EN_SOINS');

-- ---------------------------------------------------------------------
-- Données initiales : 6 boxes
-- (le compte administrateur est créé par l'application au premier
--  lancement, car son mot de passe doit être haché en Java)
-- ---------------------------------------------------------------------
INSERT OR IGNORE INTO box (nom) VALUES
    ('Box 1'), ('Box 2'), ('Box 3'), ('Box 4'), ('Box 5'), ('Box 6');

-- Version du schéma : l'application refuse une base créée par une version
-- plus ancienne (colonnes manquantes) au lieu de planter plus tard.
PRAGMA user_version = 4;
