// Point d'entrée : choisit l'écran selon la session et tient la coque (bandeau, horloge, flux en direct).

import { commande, sessionCourante, ecouterEvenements } from './api.js';
import { h, vider, heure, annoncer, dialogue } from './ui.js';
import { ROLES } from './modele.js';
import { maintenant } from './horloge.js';
import { ecranConnexion } from './vues/connexion.js';
import { ecranAccueil } from './vues/accueil.js';
import { ecranMedecin } from './vues/medecin.js';
import { ecranAdministration } from './vues/administration.js';
import { ecranAdmissions } from './vues/admissions.js';

const racine = document.getElementById('app');
let nettoyage = [];
let utilisateurCourant = null;

// Un navigateur ne garde qu'une session (cookie partagé par toutes ses fenêtres).
// Si un autre compte se connecte dans une autre fenêtre, celle-ci n'est plus valable :
// on le dit clairement au lieu de laisser croire qu'on travaille encore sous l'ancien compte.
const CLE_SESSION = 'urgences-utilisateur';

function annoncerSession(utilisateur) {
  try {
    localStorage.setItem(CLE_SESSION, JSON.stringify({ id: utilisateur.id, nom: `${utilisateur.prenom} ${utilisateur.nom}`,
      role: utilisateur.role, t: Date.now() }));
  } catch { /* stockage indisponible : sans conséquence */ }
}

window.addEventListener('storage', (e) => {
  if (e.key !== CLE_SESSION || !utilisateurCourant || !e.newValue) return;
  let autre;
  try { autre = JSON.parse(e.newValue); } catch { return; }
  if (autre.id !== utilisateurCourant.id) {
    afficherConnexion(`${autre.nom} (${ROLES[autre.role] ?? autre.role}) vient de se connecter dans ce navigateur, `
      + 'ce qui a fermé votre session. Pour travailler sur deux postes à la fois, ouvrez le second dans une '
      + 'fenêtre de navigation privée ou à l\'adresse 127.0.0.1.');
  }
});

function demonter() {
  nettoyage.forEach((f) => f());
  nettoyage = [];
}

function afficherConnexion(message) {
  demonter();
  utilisateurCourant = null;
  document.title = 'Connexion – Urgences';
  vider(racine, ecranConnexion({ surConnexion: ouvrir, message }));
}

function ouvrir(donnees) {
  demonter();
  const utilisateur = { id: Number(donnees[0]), role: donnees[1], nom: donnees[2], prenom: donnees[3] };
  utilisateurCourant = utilisateur;
  annoncerSession(utilisateur);
  const ecrans = {
    AGENT_ACCUEIL: { titre: 'Accueil administratif', creer: ecranAdmissions },
    INFIRMIER: { titre: 'Tri des patients', poste: 'Tri · IOA', creer: ecranAccueil },
    MEDECIN: { titre: 'Prise en charge médicale', creer: ecranMedecin },
    ADMIN: { titre: 'Administration', creer: ecranAdministration },
  };
  const choix = ecrans[utilisateur.role];
  document.title = `${choix.titre} – Urgences`;

  const horloge = h('time', { class: 'horloge' });
  const direct = h('span', { class: 'direct' }, 'En direct');
  const tic = () => {
    const d = maintenant();
    horloge.textContent = heure(d);
    horloge.dateTime = d.toISOString();
  };
  tic();
  const minuterie = setInterval(tic, 15000);
  sessionCourante();                                    // recale l'horloge sur le serveur
  const recalage = setInterval(sessionCourante, 5 * 60000);

  const deconnecter = async () => {
    try { await commande('DECONNEXION'); } catch { /* session déjà finie */ }
    afficherConnexion();
  };

  const nomCourt = utilisateur.role === 'ADMIN' && utilisateur.prenom === 'Compte'
    ? 'Compte admin'
    : `${utilisateur.role === 'MEDECIN' ? 'Dr ' : ''}${utilisateur.prenom} ${(utilisateur.nom ?? '').charAt(0)}.`;
  const bandeau = h('header', { class: 'bandeau' },
    h('span', { class: 'marque' }, h('span', { class: 'croix', 'aria-hidden': 'true' }), 'Urgences'),
    h('span', { class: 'poste' }, choix.poste ?? choix.titre),
    h('span', { class: 'espace' }),
    direct,
    horloge,
    h('span', { class: 'qui', title: `${utilisateur.prenom} ${utilisateur.nom}, ${ROLES[utilisateur.role]}` }, nomCourt),
    h('button', { class: 'bouton discret lien-bandeau', type: 'button', onclick: changerMonMotDePasse }, 'Mon mot de passe'),
    h('button', { class: 'bouton', type: 'button', onclick: deconnecter }, 'Se déconnecter'));

  const principal = h('main', { id: 'contenu', tabindex: '-1' });
  const alerte = h('div', { class: 'alerte', role: 'status', hidden: true });
  const titrePage = h('h1', { class: 'sr' }, choix.titre);
  vider(racine, h('div', { class: 'coque' }, bandeau, alerte, principal));

  const ecran = choix.creer(principal, utilisateur, { alerte });
  principal.prepend(titrePage);

  // Une seule connexion au flux d'événements, transmise à l'écran affiché.
  const fermerFlux = ecouterEvenements(
    (evt) => ecran.surEvenement?.(evt),
    (etat) => {
      direct.textContent = etat === 'direct' ? 'En direct' : 'Reconnexion…';
      direct.classList.toggle('coupe', etat !== 'direct');
      if (etat === 'direct') ecran.actualiser?.();   // rattrape ce qui a pu changer pendant la coupure
    });

  nettoyage.push(() => clearInterval(minuterie), () => clearInterval(recalage), fermerFlux, () => ecran.demonter?.());
}

window.addEventListener('session-expiree', (e) => {
  if (nettoyage.length > 0) {
    afficherConnexion(e.detail === 'Votre compte a été désactivé'
      ? 'Votre compte a été désactivé par l\'administration. Adressez-vous à elle pour le réactiver.'
      : 'Votre session a expiré. Reconnectez-vous pour continuer.');
  }
});

/** Chaque utilisateur peut remplacer son mot de passe (par exemple le provisoire). */
function changerMonMotDePasse() {
  const actuel = h('input', { type: 'password', name: 'actuel', autocomplete: 'current-password' });
  const nouveau = h('input', { type: 'password', name: 'nouveau', autocomplete: 'new-password' });
  const confirmation = h('input', { type: 'password', name: 'confirmation', autocomplete: 'new-password' });
  const voir = h('input', { type: 'checkbox' });
  voir.addEventListener('change', () => {
    [actuel, nouveau, confirmation].forEach((c) => { c.type = voir.checked ? 'text' : 'password'; });
  });
  dialogue({
    titre: 'Changer mon mot de passe',
    sousTitre: 'Au moins 8 caractères. Sur un clavier AZERTY, tapez les chiffres avec Maj ou le pavé numérique.',
    libelleValider: 'Enregistrer le nouveau mot de passe',
    contenu: [
      h('label', { class: 'champ' }, h('span', {}, 'Mot de passe actuel'), actuel),
      h('label', { class: 'champ' }, h('span', {}, 'Nouveau mot de passe'), nouveau),
      h('label', { class: 'champ' }, h('span', {}, 'Confirmez le nouveau mot de passe'), confirmation),
      h('label', { class: 'case' }, voir, 'Afficher les mots de passe'),
    ],
    valider: async () => {
      if (nouveau.value.length < 8) throw new Error('Le nouveau mot de passe doit contenir au moins 8 caractères.');
      if (nouveau.value !== confirmation.value) throw new Error('Les deux saisies du nouveau mot de passe sont différentes.');
      await commande('CHANGER_MDP', actuel.value, nouveau.value);
      annoncer('Votre mot de passe a été changé.');
    },
  });
  queueMicrotask(() => actuel.focus());
}

window.addEventListener('unhandledrejection', (e) => {
  annoncer(e.reason?.message || 'Erreur inattendue', { erreur: true });
});

const session = await sessionCourante();
if (session) ouvrir(session); else afficherConnexion();
