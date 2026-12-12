// Données du service : niveaux de tri et conversion des lignes du serveur.
import { maintenant as horlogeServeur } from './horloge.js';

export const NIVEAUX = {
  1: { couleur: 'Rouge', libelle: 'Immédiat', delai: 0 },
  2: { couleur: 'Orange', libelle: 'Très urgent', delai: 10 },
  3: { couleur: 'Jaune', libelle: 'Urgent', delai: 60 },
  4: { couleur: 'Vert', libelle: 'Standard', delai: 120 },
  5: { couleur: 'Bleu', libelle: 'Non urgent', delai: 240 },
};

export const CCMU = [
  ['1', 'État stable, aucun acte complémentaire'],
  ['2', 'État stable, actes complémentaires au service'],
  ['3', "État susceptible de s'aggraver, sans risque vital"],
  ['4', 'Pronostic vital engagé, sans réanimation'],
  ['5', 'Pronostic vital engagé, réanimation'],
  ['P', 'Problème psychologique ou psychiatrique dominant'],
  ['D', "Décédé à l'arrivée"],
];

export const ORIENTATIONS = [
  ['DOMICILE', 'Retour à domicile'],
  ['HOSPITALISATION', 'Hospitalisation'],
  ['TRANSFERT', 'Transfert vers un autre établissement'],
  ['SORTIE_CONTRE_AVIS', 'Sortie contre avis médical'],
];

export const ROLES = {
  AGENT_ACCUEIL: 'Accueil administratif',
  INFIRMIER: 'Infirmier(ère) d\'accueil (IOA)',
  MEDECIN: 'Médecin',
  ADMIN: 'Administration',
};

/** Filières de soins, dans l'ordre d'affichage (codes du serveur). */
export const FILIERES = [
  ['MEDECINE', 'Médecine'],
  ['TRAUMATOLOGIE', 'Traumatologie'],
  ['PEDIATRIE', 'Pédiatrie'],
  ['CIRCUIT_COURT', 'Circuit court'],
];
export const NOM_FILIERE = Object.fromEntries(FILIERES);
export const codesFilieres = (texte) => (texte ? String(texte).split(',').filter(Boolean) : []);

export const COUVERTURES = [
  ['AMO_CNSS', 'AMO CNSS (salarié du privé)'],
  ['AMO_TNS', 'AMO travailleur indépendant'],
  ['AMO_CNOPS', 'AMO CNOPS (fonctionnaire)'],
  ['AMO_TADAMON', 'AMO Tadamon (ex-RAMED)'],
  ['AMO_ACHAMIL', 'AMO Achamil'],
  ['ASSURANCE_PRIVEE', 'Assurance privée'],
  ['AUCUNE', 'Sans couverture'],
];

export const MODES_ARRIVEE = [
  ['MOYENS_PERSONNELS', 'Moyens personnels'],
  ['AMBULANCE', 'Ambulance'],
  ['SAMU', 'SAMU'],
  ['PROTECTION_CIVILE', 'Protection civile'],
  ['FORCES_ORDRE', 'Police ou gendarmerie'],
];

export const STATUTS = {
  ATTENTE_TRI: 'Attend le tri',
  EN_ATTENTE: 'En salle d\'attente',
  EN_SOINS: 'En soins',
  TERMINE: 'Sorti(e)',
};

export const GROUPES_SANGUINS = ['A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-'];

export const libelle = (liste, code) => (liste.find(([c]) => c === code) ?? [code, code ?? ''])[1];

// « 2026-11-15T17:00:00 » est une heure locale : new Date() la lit comme telle.
const date = (s) => (s ? new Date(s) : null);

export const versAttente = (l) => ({
  id: Number(l[0]), nom: l[1], prenom: l[2], niveau: Number(l[3]),
  echeance: date(l[5]), motif: l[6], arrivee: date(l[7]), patientId: Number(l[9]), filiere: l[10] || null,
});

export const versATrier = (l) => ({
  id: Number(l[0]), nom: l[1], prenom: l[2], arrivee: date(l[3]), motif: l[4], patientId: Number(l[5]),
});

export const versArrivee = (l) => ({
  id: Number(l[0]), nom: l[1], prenom: l[2], arrivee: date(l[3]), statut: l[4], mode: l[5], patientId: Number(l[6]),
});

export const versPatientConnu = (l) => ({
  id: Number(l[0]), nom: l[1], prenom: l[2], naissance: l[3], sexe: l[4], cin: l[5], telephone: l[6],
  adresse: l[7], contactNom: l[8], contactTelephone: l[9], couverture: l[10], numeroCouverture: l[11],
});

export const versDossier = (d) => ({
  id: Number(d[0]), nom: d[1], prenom: d[2], naissance: d[3], sexe: d[4], cin: d[5], telephone: d[6],
  couverture: d[7], groupe: d[8], allergies: d[9], antecedents: d[10], traitements: d[11],
  contactNom: d[12], contactTelephone: d[13],
});

export const versVenue = (l) => ({
  id: Number(l[0]), arrivee: date(l[1]), motif: l[2], niveau: l[3] == null ? null : Number(l[3]), statut: l[4],
  ccmu: l[5], orientation: l[6], diagnostic: l[7], sortie: date(l[8]),
});

export const versEvaluation = (l) => ({
  date: date(l[0]), niveau: Number(l[1]), auteur: l[2], commentaire: l[3],
  constantes: { tas: l[4], tad: l[5], fc: l[6], fr: l[7], spo2: l[8], temp: l[9], douleur: l[10], glasgow: l[11], glycemie: l[12] },
});

export const versObservation = (l) => ({ date: date(l[0]), auteur: l[1], texte: l[2] });

/** Âge en années à partir de « AAAA-MM-JJ ». */
export function age(naissance) {
  if (!naissance) return null;
  const n = new Date(naissance);
  const a = horlogeServeur();
  let ans = a.getFullYear() - n.getFullYear();
  if (a.getMonth() < n.getMonth() || (a.getMonth() === n.getMonth() && a.getDate() < n.getDate())) ans -= 1;
  return ans;
}

export const versBox = (l) => ({ id: Number(l[0]), nom: l[1], libre: Number(l[2]) === 1, passageId: l[3], filiere: l[4] || null });

/** Même règle que le serveur : un box de la filière du patient, sinon un box partagé ; tout box pour un rouge. */
export function boxPour(boxes, p) {
  const rang = (b) => (b.filiere === p.filiere ? 0 : b.filiere === null ? 1 : 2);
  return boxes
    .filter((b) => b.libre && (p.niveau === 1 || b.filiere === null || b.filiere === p.filiere))
    .sort((a, b) => rang(a) - rang(b) || a.id - b.id)[0] ?? null;
}

export const versSoin = (l) => ({
  id: Number(l[0]), nom: l[1], prenom: l[2], motif: l[3], niveau: Number(l[4]), depuis: date(l[5]),
  patientId: Number(l[6]), filiere: l[7] || null,
});

export const versStatFiliere = (l) => ({
  filiere: l[0], orientes: Number(l[1]), enAttente: Number(l[2]), nombre: Number(l[3]),
  attente: Number(l[4]), taux: Number(l[5]),
});

export const versStat = (l) => ({
  niveau: Number(l[0]), nombre: Number(l[1]), attente: Number(l[2]), taux: Number(l[3]),
});

export const versJournal = (l) => ({ date: date(l[0]), utilisateur: l[1], action: l[2], details: l[3] });

export const nomComplet = (p) => `${p.nom} ${p.prenom}`;

/** Minutes écoulées depuis une date. */
export const minutesDepuis = (d, maintenant = horlogeServeur()) => Math.max(0, Math.floor((maintenant - d) / 60000));
