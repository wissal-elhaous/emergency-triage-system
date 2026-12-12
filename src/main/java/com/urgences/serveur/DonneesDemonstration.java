package com.urgences.serveur;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.BoxDao;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.modele.Administrateur;
import com.urgences.modele.AgentAccueil;
import com.urgences.modele.Box;
import com.urgences.modele.Ccmu;
import com.urgences.modele.Constantes;
import com.urgences.modele.Couverture;
import com.urgences.modele.Filiere;
import com.urgences.modele.Infirmier;
import com.urgences.modele.Medecin;
import com.urgences.modele.ModeArrivee;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Orientation;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;
import com.urgences.modele.Role;
import com.urgences.service.ServiceAffectation;
import com.urgences.service.ServiceAuthentification;
import com.urgences.service.ServiceDossier;
import com.urgences.service.ServiceTriage;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Set;

/**
 * Remplit une base neuve avec des données de démonstration FICTIVES : personnel, patients,
 * passages des jours précédents (dossier médical), patients en soins, en attente et à trier.
 *
 * <p>Tout passe par les services, donc par les mêmes règles que l'application : une donnée
 * impossible dans l'application est impossible ici aussi. Les heures sont calculées à partir
 * du moment du lancement, pour que les attentes affichées restent réalistes.</p>
 *
 * <p>Utilisé seulement si la variable d'environnement {@code URGENCES_DONNEES_DEMO} est définie
 * (script {@code installer-base-demo.bat}).</p>
 */
public final class DonneesDemonstration {

    /** Horloge que l'on fait avancer à la main, pour dater les événements dans le passé. */
    private static final class HorlogeDemo extends Clock {
        private Instant instant;
        private final ZoneId zone = ZoneId.systemDefault();

        HorlogeDemo(Instant depart) {
            this.instant = depart;
        }

        void regler(Instant nouvel) {
            this.instant = nouvel;
        }

        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return instant; }
    }

    private final BaseDeDonnees bdd;
    private final ServiceAuthentification auth;
    private final Instant maintenant = Instant.now();
    private final HorlogeDemo horloge = new HorlogeDemo(maintenant);
    private final ServiceTriage triage;
    private final ServiceAffectation affectation;
    private final ServiceDossier dossier;

    private AgentAccueil accueil;
    private AgentAccueil accueil2;
    private Infirmier ioa;
    private Infirmier ioa2;
    private Infirmier ioa3;
    private Medecin benali;
    private Medecin elFassi;
    private Medecin naji;
    private Medecin tahiri;

    private DonneesDemonstration(BaseDeDonnees bdd, ServiceAuthentification auth) {
        this.bdd = bdd;
        this.auth = auth;
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        this.triage = new ServiceTriage(bdd, diffuseur, horloge);
        this.affectation = new ServiceAffectation(bdd, triage, diffuseur, horloge);
        this.dossier = new ServiceDossier(bdd, horloge);
    }

    /**
     * Remplit la base si elle ne contient encore aucun patient.
     *
     * @return vrai si les données ont été créées
     */
    public static boolean remplirSiVide(BaseDeDonnees bdd, ServiceAuthentification auth, char[] mdpAdmin)
            throws SQLException {
        int existants = bdd.lire(c -> {
            try (var st = c.createStatement(); var rs = st.executeQuery(
                    "SELECT (SELECT COUNT(*) FROM patient) + (SELECT COUNT(*) FROM utilisateur) - 1")) {
                return rs.getInt(1);
            }
        });
        if (existants > 0) {                       // seulement sur une base neuve (le compte admin seul)
            return false;
        }
        new DonneesDemonstration(bdd, auth).remplir(mdpAdmin);
        return true;
    }

    private void remplir(char[] mdpAdmin) throws SQLException {
        Administrateur admin = (Administrateur) auth.connecter("admin", mdpAdmin);
        creerPersonnel(admin);
        bdd.transaction(c -> {
            BoxDao boxes = new BoxDao();
            for (Box b : boxes.trouverTous(c)) {
                if (b.getNom().equals("Box 6")) {
                    boxes.reserver(c, b.getId(), Filiere.PEDIATRIE);
                }
            }
            return null;
        });
        creerHistorique();
        creerJourneeEnCours();
        // Le journal ne garde qu'une ligne : les actions ci-dessus ont été datées artificiellement.
        bdd.transaction(c -> {
            try (var st = c.createStatement()) {
                st.executeUpdate("DELETE FROM journal");
            }
            new com.urgences.dao.JournalDao().ecrire(c, admin.getId(), "DONNEES_DEMO",
                    "Base de démonstration créée (patients et personnel fictifs)");
            return null;
        });
    }

    // ------------------------------------------------------------------
    // Personnel
    // ------------------------------------------------------------------

    private void creerPersonnel(Administrateur admin) throws SQLException {
        accueil = (AgentAccueil) auth.creerUtilisateur(admin, "accueil", "Accueil123".toCharArray(),
                Role.AGENT_ACCUEIL, "IDRISSI", "Leila");
        accueil2 = (AgentAccueil) auth.creerUtilisateur(admin, "accueil2", "Accueil456".toCharArray(),
                Role.AGENT_ACCUEIL, "BENJELLOUN", "Hamza");
        ioa = (Infirmier) auth.creerUtilisateur(admin, "ioa", "Infirmiere1".toCharArray(),
                Role.INFIRMIER, "MARTIN", "Sophie");
        ioa2 = (Infirmier) auth.creerUtilisateur(admin, "ioa2", "Infirmier2".toCharArray(),
                Role.INFIRMIER, "ALAMI", "Youssef");
        ioa3 = (Infirmier) auth.creerUtilisateur(admin, "ioa3", "Infirmiere3".toCharArray(),
                Role.INFIRMIER, "CHAOUI", "Nadia");
        benali = (Medecin) auth.creerUtilisateur(admin, "doc", "Medecin123".toCharArray(),
                Role.MEDECIN, "BENALI", "Karim", EnumSet.of(Filiere.MEDECINE));
        elFassi = (Medecin) auth.creerUtilisateur(admin, "doc2", "Medecin456".toCharArray(),
                Role.MEDECIN, "EL FASSI", "Amine", EnumSet.of(Filiere.TRAUMATOLOGIE, Filiere.CIRCUIT_COURT));
        naji = (Medecin) auth.creerUtilisateur(admin, "doc3", "Medecin789".toCharArray(),
                Role.MEDECIN, "NAJI", "Salma", EnumSet.of(Filiere.PEDIATRIE));
        tahiri = (Medecin) auth.creerUtilisateur(admin, "doc4", "Medecin321".toCharArray(),
                Role.MEDECIN, "TAHIRI", "Omar", Set.of());        // polyvalent
    }

    // ------------------------------------------------------------------
    // Patients
    // ------------------------------------------------------------------

    private static Patient patient(String nom, String prenom, String naissance, String sexe, String tel,
                                   String cin, String adresse, String contact, String telContact,
                                   Couverture couverture, String numero,
                                   String groupe, String allergies, String antecedents, String traitements) {
        Patient p = new Patient(0, nom, prenom, LocalDate.parse(naissance), sexe, tel);
        p.renseignerAdministratif(cin, tel, adresse, contact, telContact, couverture, numero);
        p.renseignerMedical(groupe, allergies, antecedents, traitements);
        return p;
    }

    private static Constantes cst(Integer tas, Integer tad, Integer fc, Integer fr, Integer spo2, Double temp,
                                  Integer douleur, Integer glasgow, Double glycemie) {
        return new Constantes(tas, tad, fc, fr, spo2, temp, douleur, glasgow, glycemie);
    }

    private void a(Duration avant) {
        horloge.regler(maintenant.minus(avant));
    }

    private static Duration jours(int j, int heure) {
        // « il y a j jours, vers telle heure » approximativement : j jours moins un décalage dans la journée
        return Duration.ofDays(j).minusHours(heure);
    }

    /** Un passage complet : arrivée, tri, appel, observation, sortie. */
    private Passage parcoursComplet(Patient p, String motif, ModeArrivee mode, AgentAccueil agent, Infirmier inf,
                                    NiveauTri niveau, Constantes c, Filiere filiere, Medecin medecin,
                                    String observation, Ccmu ccmu, Orientation orientation, String diagnostic,
                                    Duration debut) throws SQLException {
        Passage passage = arriveeEtTri(p, motif, mode, agent, inf, niveau, c, filiere, debut, Duration.ofMinutes(6));
        a(debut.minusMinutes(12 + niveau.getNiveau() * 4L));
        affectation.appelerPatientSuivant(medecin);
        a(debut.minusMinutes(30 + niveau.getNiveau() * 4L));
        dossier.observer(passage.getId(), observation, medecin);
        if (ccmu != null) {
            a(debut.minusMinutes(75 + niveau.getNiveau() * 5L));
            affectation.cloturerPassage(passage.getId(), ccmu, orientation, diagnostic, medecin);
        }
        return passage;
    }

    private Passage arriveeEtTri(Patient p, String motif, ModeArrivee mode, AgentAccueil agent, Infirmier inf,
                                 NiveauTri niveau, Constantes c, Filiere filiere,
                                 Duration arrivee, Duration delaiTri) throws SQLException {
        a(arrivee);
        Passage passage = triage.enregistrerArrivee(p, motif, mode, agent);
        if (niveau != null) {
            a(arrivee.minus(delaiTri));
            triage.trier(passage.getId(), niveau, inf, c, null, filiere);
        }
        return passage;
    }

    private Patient elKhatib;

    private void creerHistorique() throws SQLException {
        elKhatib = patient("El Khatib", "Rachid", "1962-04-18", "M", "0661458712", "K345678",
                "24 rue Oued Fès, Fès", "El Khatib Samira", "0662014785", Couverture.AMO_CNOPS, "CN-4471258",
                "O+", "Aspirine", "Hypertension artérielle, diabète de type 2", "Amlodipine 5 mg, metformine 1000 mg");
        parcoursComplet(elKhatib, "Douleur thoracique à l'effort", ModeArrivee.MOYENS_PERSONNELS, accueil, ioa,
                NiveauTri.ORANGE, cst(158, 92, 96, 18, 97, 36.9, 6, 15, 1.6), Filiere.MEDECINE, benali,
                "Douleur rétrosternale à l'effort, calmée au repos. ECG sans sus-décalage, troponine négative.",
                Ccmu.depuisCode("3"), Orientation.HOSPITALISATION, "Angor stable, hospitalisation en cardiologie",
                jours(12, 10));

        Patient ziani = patient("Ziani", "Imane", "1995-09-02", "F", "0677123456", "BH112233",
                "8 avenue Moulay Youssef, Meknès", "Ziani Abdelkader", "0661223344", Couverture.AMO_CNSS, "CS-9921034",
                "A+", null, null, null);
        parcoursComplet(ziani, "Douleurs abdominales et vomissements", ModeArrivee.MOYENS_PERSONNELS, accueil2, ioa2,
                NiveauTri.JAUNE, cst(112, 70, 104, 18, 98, 38.1, 6, 15, 0.9), Filiere.MEDECINE, tahiri,
                "Abdomen souple, douleur diffuse, pas de défense. Diarrhée depuis la veille.",
                Ccmu.depuisCode("2"), Orientation.DOMICILE, "Gastro-entérite aiguë", jours(5, 6));

        Patient ouazzani = patient("Ouazzani", "Adam", "2017-03-11", "M", "0654789632", null,
                "15 derb Sidi Ahmed, Fès", "Ouazzani Meryem (mère)", "0654789632", Couverture.AMO_TADAMON, "TD-5521478",
                "B+", null, "Asthme du nourrisson", null);
        parcoursComplet(ouazzani, "Fièvre 39,5 °C et toux depuis 3 jours", ModeArrivee.MOYENS_PERSONNELS, accueil, ioa3,
                NiveauTri.JAUNE, cst(100, 60, 118, 24, 96, 39.4, 3, 15, null), Filiere.PEDIATRIE, naji,
                "Crépitants base droite, enfant tonique. Radiographie : foyer lobaire inférieur droit.",
                Ccmu.depuisCode("2"), Orientation.DOMICILE, "Pneumopathie aiguë, antibiotique oral", jours(3, 9));

        Patient lahlou = patient("Lahlou", "Karim", "1988-12-25", "M", "0612457896", "AB556677",
                "Résidence Al Andalous, Rabat", "Lahlou Nadia", "0613245789", Couverture.ASSURANCE_PRIVEE, "AX-77125",
                "AB+", null, null, null);
        parcoursComplet(lahlou, "Chute à moto, douleur du poignet droit", ModeArrivee.PROTECTION_CIVILE, accueil2, ioa,
                NiveauTri.JAUNE, cst(132, 80, 92, 16, 99, 36.8, 7, 15, null), Filiere.TRAUMATOLOGIE, elFassi,
                "Déformation du poignet droit, pouls radial présent. Radiographie : fracture du radius distal.",
                Ccmu.depuisCode("3"), Orientation.HOSPITALISATION, "Fracture du radius distal, avis orthopédique",
                jours(2, 4));
    }

    private void creerJourneeEnCours() throws SQLException {
        Duration h = Duration.ofMinutes(60);

        // Déjà repartie ce matin
        Patient sebti = patient("Sebti", "Hajar", "1979-06-30", "F", "0661987412", "D998877",
                "3 rue Tarik Ibn Ziad, Fès", "Sebti Ali", "0667451239", Couverture.AMO_CNSS, "CS-7784512",
                "O-", "Pénicilline", "Asthme", "Salbutamol à la demande");
        parcoursComplet(sebti, "Crise d'asthme", ModeArrivee.SAMU, accueil, ioa2,
                NiveauTri.ORANGE, cst(128, 78, 112, 28, 91, 37.1, 4, 15, null), Filiere.MEDECINE, tahiri,
                "Sibilants diffus, amélioration nette après trois aérosols.",
                Ccmu.depuisCode("2"), Orientation.DOMICILE, "Exacerbation d'asthme modérée", h.multipliedBy(5));

        // En soins en ce moment
        parcoursComplet(elKhatib, "Malaise avec palpitations", ModeArrivee.AMBULANCE, accueil2, ioa,
                NiveauTri.ORANGE, cst(165, 98, 138, 20, 96, 36.8, 3, 15, 1.9), Filiere.MEDECINE, benali,
                "Palpitations depuis 2 h. ECG : fibrillation atriale rapide. Monitorage en cours.",
                null, null, null, Duration.ofMinutes(95));
        Patient filali = patient("Filali", "Mehdi", "2001-01-14", "M", "0698745123", "CD445566",
                "12 boulevard Allal El Fassi, Fès", "Filali Rachida", "0661324578", Couverture.AMO_CNSS, "CS-3321457",
                null, null, null, null);
        parcoursComplet(filali, "Plaie profonde de l'avant-bras gauche", ModeArrivee.MOYENS_PERSONNELS, accueil, ioa3,
                NiveauTri.JAUNE, cst(124, 76, 88, 16, 99, 36.7, 5, 15, null), Filiere.TRAUMATOLOGIE, elFassi,
                "Plaie de 6 cm, pas d'atteinte tendineuse. Suture prévue.",
                null, null, null, Duration.ofMinutes(80));

        // En salle d'attente (triés)
        arriveeEtTri(patient("Bouzidi", "Aïcha", "1950-11-05", "F", "0535641278", "F223344",
                        "Douar Ouled Ali, Sefrou", "Bouzidi Hassan (fils)", "0662781245", Couverture.AMO_TADAMON,
                        "TD-1145236", "A-", null, "Arthrose, hypertension", "Ramipril 5 mg"),
                "Vertiges et chute à domicile", ModeArrivee.AMBULANCE, accueil2, ioa, NiveauTri.JAUNE,
                cst(98, 60, 84, 16, 97, 36.6, 4, 15, 1.1), Filiere.MEDECINE,
                Duration.ofMinutes(140), Duration.ofMinutes(8));
        arriveeEtTri(patient("Kettani", "Lina", "2020-07-21", "F", "0661472583", null,
                        "45 rue Abdelkrim Khattabi, Fès", "Kettani Sara (mère)", "0661472583", Couverture.AMO_CNSS,
                        "CS-8812547", null, "Arachides", null, null),
                "Fièvre 38,4 °C et douleur d'oreille", ModeArrivee.MOYENS_PERSONNELS, accueil, ioa3, NiveauTri.VERT,
                cst(null, null, 98, 20, 98, 38.4, 4, 15, null), Filiere.PEDIATRIE,
                Duration.ofMinutes(110), Duration.ofMinutes(5));
        arriveeEtTri(patient("Hamdi", "Soufiane", "1999-05-17", "M", "0623457812", "G667788",
                        "Cité universitaire Dhar El Mehraz, Fès", "Hamdi Fatima", "0535114477", Couverture.AUCUNE,
                        null, null, null, null, null),
                "Entorse du genou droit au football", ModeArrivee.MOYENS_PERSONNELS, accueil2, ioa2, NiveauTri.VERT,
                cst(126, 74, 80, 14, 99, 36.9, 4, 15, null), Filiere.TRAUMATOLOGIE,
                Duration.ofMinutes(90), Duration.ofMinutes(7));
        arriveeEtTri(patient("Mansouri", "Salma", "2003-08-08", "F", "0700124578", "JA334455",
                        "Hay Saada, Fès", "Mansouri Ahmed", "0661001122", Couverture.AMO_CNSS, "CS-6654781",
                        null, null, null, null),
                "Petite coupure au doigt", ModeArrivee.MOYENS_PERSONNELS, accueil, ioa, NiveauTri.BLEU,
                cst(118, 72, 76, 14, 99, 36.7, 2, 15, null), Filiere.CIRCUIT_COURT,
                Duration.ofMinutes(70), Duration.ofMinutes(4));
        arriveeEtTri(patient("Rami", "Nabil", "1985-02-27", "M", "0614785236", "H778899",
                        "22 avenue des FAR, Fès", "Rami Khadija", "0614785200", Couverture.AMO_CNOPS, "CN-2214578",
                        "B-", null, "Coliques néphrétiques", null),
                "Douleur lombaire droite très intense", ModeArrivee.MOYENS_PERSONNELS, accueil2, ioa2, NiveauTri.ORANGE,
                cst(146, 88, 104, 20, 98, 37.2, 9, 15, null), Filiere.MEDECINE,
                Duration.ofMinutes(35), Duration.ofMinutes(4));
        arriveeEtTri(patient("Cherkaoui", "Driss", "1945-10-12", "M", "0535652147", "BE778812",
                        "Rue Talaa Seghira, Fès", "Cherkaoui Latifa (fille)", "0662451298", Couverture.AMO_CNOPS,
                        "CN-0012457", "A+", null, "Infarctus en 2019, tabagisme ancien", "Bisoprolol, atorvastatine, aspirine"),
                "Douleur thoracique avec sueurs", ModeArrivee.SAMU, accueil, ioa3, NiveauTri.ROUGE,
                cst(88, 54, 112, 26, 90, 36.4, 8, 14, 1.4), Filiere.MEDECINE,
                Duration.ofMinutes(6), Duration.ofMinutes(2));

        // Arrivés, pas encore triés
        arriveeEtTri(patient("Touil", "Ghita", "1992-04-03", "F", "0645781236", "BK445500",
                        "Lotissement Wafa, Fès", "Touil Omar", "0645780000", Couverture.AMO_CNSS, "CS-4478123",
                        null, null, "Migraines", null),
                "Maux de tête intenses depuis ce matin", ModeArrivee.MOYENS_PERSONNELS, accueil2, null, null, null, null,
                Duration.ofMinutes(12), Duration.ZERO);
        arriveeEtTri(patient("Saidi", "Anas", "2010-09-19", "M", "0612003344", null,
                        "Route d'Imouzzer, Fès", "Saidi Houda (mère)", "0612003344", Couverture.AMO_TADAMON,
                        "TD-7781452", null, null, null, null),
                "Douleur au bras après une chute à l'école", ModeArrivee.MOYENS_PERSONNELS, accueil, null, null, null, null,
                Duration.ofMinutes(4), Duration.ZERO);
    }
}
