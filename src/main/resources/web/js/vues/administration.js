// Poste d'administration : activité du jour, comptes, journal des actions.

import { commande } from '../api.js';
import { h, vider, dateHeure, duree, annoncer, annoncerErreur, aujourdHui, regrouper, dialogue } from '../ui.js';
import { NIVEAUX, ROLES, versStat, versBox, versJournal, FILIERES, NOM_FILIERE, codesFilieres, versStatFiliere } from '../modele.js';
import { rendreBoxes } from './medecin.js';

const ACTIONS = {
  CONNEXION: 'Connexion',
  CONSULTATION_DOSSIER: 'Consultation de dossier',
  MAJ_ANTECEDENTS: 'Mise à jour des antécédents',
  OBSERVATION: 'Observation médicale',
  REINIT_MDP: 'Nouveau mot de passe',
  CHANGEMENT_MDP: 'Changement de mot de passe',
  DESACTIVATION: 'Désactivation de compte',
  REACTIVATION: 'Réactivation de compte',
  FILIERES: 'Filières d\'un médecin',
  BOX_FILIERE: 'Réservation d\'un box',
  ECHEC_CONNEXION: 'Échec de connexion',
  ARRIVEE: 'Arrivée',
  TRIAGE: 'Tri',
  RETRIAGE: 'Re-tri',
  PRISE_EN_CHARGE: 'Prise en charge',
  SORTIE: 'Sortie',
  CREATION_UTILISATEUR: 'Création de compte',
  CREATION_ADMIN_INITIAL: 'Création du compte admin',
};

/** Mot de passe provisoire lisible, sans caractères ambigus (l/1, O/0), facile à dicter. */
function genererMotDePasse() {
  const consonnes = 'bcdfghjkmnprstvz';
  const voyelles = 'aeiou';
  const hasard = new Uint32Array(9);
  crypto.getRandomValues(hasard);
  const syllabe = (i) => consonnes[hasard[i] % consonnes.length] + voyelles[hasard[i + 1] % voyelles.length];
  const mot = (i) => {
    const m = syllabe(i) + syllabe(i + 2);
    return m[0].toUpperCase() + m.slice(1);
  };
  return `${mot(0)}-${mot(4)}-${20 + (hasard[8] % 80)}`;
}

export function ecranAdministration(principal, moi) {
  const panneaux = {};
  let actif = 'activite';

  // --- Onglets (motif ARIA « tabs », flèches gauche/droite) ------------
  const definitions = [
    ['activite', 'Activité du jour'],
    ['comptes', 'Comptes'],
    ['journal', 'Journal des actions'],
  ];
  const onglets = h('div', { class: 'onglets', role: 'tablist', 'aria-label': 'Sections d\'administration' });
  const boutons = definitions.map(([id, titre], i) => {
    const b = h('button', { role: 'tab', id: `onglet-${id}`, 'aria-controls': `panneau-${id}`, type: 'button',
      onclick: () => choisir(id) }, titre);
    b.addEventListener('keydown', (e) => {
      const decalage = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
      if (decalage) {
        const suivant = definitions[(i + decalage + definitions.length) % definitions.length][0];
        choisir(suivant);
        document.getElementById(`onglet-${suivant}`).focus();
      }
    });
    return b;
  });
  onglets.append(...boutons);

  function choisir(id) {
    actif = id;
    boutons.forEach((b, i) => {
      const selectionne = definitions[i][0] === id;
      b.setAttribute('aria-selected', String(selectionne));
      b.tabIndex = selectionne ? 0 : -1;
    });
    Object.entries(panneaux).forEach(([cle, p]) => { p.hidden = cle !== id; });
    if (id === 'journal') chargerJournal();
    if (id === 'comptes') chargerComptes();
    if (id === 'activite') chargerActivite();
  }

  // --- Activité du jour ------------------------------------------------
  const jour = h('input', { type: 'date', value: aujourdHui(), max: aujourdHui() });
  jour.addEventListener('change', () => chargerActivite());
  const zoneStats = h('div');
  const zoneBoxes = h('div');
  const zoneFilieres = h('div');

  async function chargerActivite() {
    try {
      const [stats, boxes, parFiliere] = await Promise.all([commande('STATS', jour.value || aujourdHui()),
        commande('BOXES'), commande('STATS_FILIERES', jour.value || aujourdHui())]);
      const filieres = parFiliere.map(versStatFiliere);
      vider(zoneFilieres, h('table', {},
        h('caption', { class: 'sr' }, 'Activité par filière de soins'),
        h('thead', {}, h('tr', {},
          h('th', { scope: 'col' }, 'Filière'),
          h('th', { scope: 'col', class: 'nombre' }, 'Orientés'),
          h('th', { scope: 'col', class: 'nombre' }, 'En attente'),
          h('th', { scope: 'col', class: 'nombre' }, 'Pris en charge'),
          h('th', { scope: 'col', class: 'nombre' }, 'Attente moyenne'),
          h('th', { scope: 'col' }, 'Vus dans le délai'))),
        h('tbody', {}, filieres.map((l) => h('tr', {},
          h('th', { scope: 'row' }, NOM_FILIERE[l.filiere] ?? l.filiere),
          h('td', { class: 'nombre' }, l.orientes),
          h('td', { class: 'nombre' }, l.enAttente),
          h('td', { class: 'nombre' }, l.nombre),
          h('td', { class: 'nombre' }, l.nombre ? duree(l.attente) : '–'),
          h('td', {}, l.nombre
            ? h('div', { class: 'taux' },
              h('div', { class: 'barre', role: 'img', 'aria-label': `${Math.round(l.taux * 100)} % dans le délai` },
                h('span', { style: { '--taux': l.taux } })),
              h('b', {}, `${Math.round(l.taux * 100)} %`))
            : '–'))))));
      const lignes = stats.map(versStat);
      const total = lignes.reduce((t, l) => t + l.nombre, 0);
      vider(zoneStats,
        h('p', { class: 'resume' }, total === 0
          ? 'Aucun patient pris en charge par un médecin ce jour-là.'
          : `${total} patient${total > 1 ? 's' : ''} pris en charge par un médecin ce jour-là.`),
        h('table', {},
          h('caption', { class: 'sr' }, 'Indicateurs par niveau de tri'),
          h('thead', {}, h('tr', {},
            h('th', { scope: 'col' }, 'Niveau'),
            h('th', { scope: 'col', class: 'nombre' }, 'Pris en charge'),
            h('th', { scope: 'col', class: 'nombre' }, 'Attente moyenne'),
            h('th', { scope: 'col' }, 'Vus dans le délai'))),
          h('tbody', {}, lignes.map((l) => {
            const n = NIVEAUX[l.niveau];
            return h('tr', { class: `niveau-${l.niveau}` },
              h('th', { scope: 'row' }, h('span', { class: 'niveau-cellule' },
                h('span', { class: 'pastille' }, l.niveau), `${n.couleur}, ${n.libelle.toLowerCase()}`)),
              h('td', { class: 'nombre' }, l.nombre),
              h('td', { class: 'nombre' }, l.nombre ? duree(l.attente) : '–'),
              h('td', {}, l.nombre
                ? h('div', { class: 'taux' },
                  h('div', { class: 'barre', role: 'img', 'aria-label': `${Math.round(l.taux * 100)} % dans le délai` },
                    h('span', { style: { '--taux': l.taux } })),
                  h('b', {}, `${Math.round(l.taux * 100)} %`))
                : '–'));
          }))));
      const lesBoxes = boxes.map(versBox);
      vider(zoneBoxes, rendreBoxes(lesBoxes),
        h('details', { class: 'reservation-boxes' },
          h('summary', {}, 'Réserver des boxes à une filière'),
          h('p', { class: 'aide' }, 'Un box réservé n\'accueille que les patients de sa filière, sauf une urgence vitale (niveau 1). '
            + 'Les boxes partagés accueillent tout le monde.'),
          h('ul', { class: 'liste-reservations' }, lesBoxes.map((b) => {
            const choix = h('select', { 'aria-label': `Filière du ${b.nom}` },
              h('option', { value: '' }, 'Partagé'),
              FILIERES.map(([code, libelle]) => h('option', { value: code, selected: b.filiere === code }, libelle)));
            choix.addEventListener('change', async () => {
              try {
                await commande('BOX_FILIERE', b.id, choix.value);
                annoncer(`${b.nom} : ${choix.value ? `réservé à la filière ${NOM_FILIERE[choix.value].toLowerCase()}` : 'partagé'}.`);
                await chargerActivite();
              } catch (err) {
                annoncerErreur(err);
              }
            });
            return h('li', {}, h('span', {}, b.nom), choix);
          }))));
    } catch (err) {
      annoncerErreur(err);
    }
  }

  panneaux.activite = h('div', { role: 'tabpanel', id: 'panneau-activite', 'aria-labelledby': 'onglet-activite' },
    h('div', { class: 'grille-admin' },
      h('section', { class: 'volet', 'aria-labelledby': 'titre-stats' },
        h('header', {}, h('h2', { id: 'titre-stats' }, 'Délais de prise en charge')),
        h('div', { class: 'outils' }, h('label', { class: 'champ' }, h('span', {}, 'Journée'), jour)),
        zoneStats),
      h('div', { class: 'colonne' },
        h('section', { class: 'volet', 'aria-labelledby': 'titre-boxes-admin' },
          h('header', {}, h('h2', { id: 'titre-boxes-admin' }, 'Boxes en ce moment')),
          zoneBoxes,
          h('p', { class: 'aide lien-affichage' }, 'Écran pour la salle d\'attente (numéros seulement, sans nom) : ',
            h('a', { href: '/affichage', target: '_blank', rel: 'noopener' }, 'ouvrir l\'affichage'))),
        h('section', { class: 'volet', 'aria-labelledby': 'titre-filieres' },
          h('header', {}, h('h2', { id: 'titre-filieres' }, 'Par filière')),
          zoneFilieres))));

  // --- Comptes ---------------------------------------------------------
  const zoneComptes = h('div');

  async function chargerComptes() {
    try {
      const comptes = (await commande('COMPTES')).map((l) => ({
        id: Number(l[0]), login: l[1], role: l[2], nom: l[3], prenom: l[4], actif: Number(l[5]) === 1,
        derniere: l[6] ? new Date(l[6]) : null, filieres: codesFilieres(l[7]),
      }));
      const actifs = comptes.filter((c) => c.actif).length;
      vider(zoneComptes,
        h('p', { class: 'resume' }, `${comptes.length} compte${comptes.length > 1 ? 's' : ''}, dont ${actifs} actif${actifs > 1 ? 's' : ''}`),
        h('div', { class: 'defilement' }, h('table', { class: 'comptes' },
          h('thead', {}, h('tr', {}, ['Personne', 'Identifiant', 'Rôle', 'État', 'Dernière connexion', '']
            .map((t) => h('th', { scope: 'col' }, t)))),
          h('tbody', {}, comptes.map((c) => h('tr', { class: c.actif ? null : 'inactif' },
            h('td', {}, h('strong', {}, `${c.prenom} ${c.nom}`), c.id === moi.id ? h('span', { class: 'aide' }, ' (vous)') : ''),
            h('td', {}, c.login),
            h('td', {}, ROLES[c.role] ?? c.role,
              c.role === 'MEDECIN' ? h('span', { class: 'sous-role' },
                c.filieres.length ? c.filieres.map((f) => NOM_FILIERE[f] ?? f).join(', ') : 'Polyvalent') : ''),
            h('td', {}, h('span', { class: `etat ${c.actif ? 'actif' : 'desactive'}` }, c.actif ? 'Actif' : 'Désactivé')),
            h('td', {}, c.derniere ? dateHeure(c.derniere) : 'Jamais'),
            h('td', { class: 'actions-compte' },
              c.role === 'MEDECIN' ? h('button', { class: 'bouton discret', type: 'button', onclick: () => changerFilieres(c),
                'aria-label': `Filières de ${c.prenom} ${c.nom}` }, 'Filières') : null,
              h('button', { class: 'bouton discret', type: 'button', onclick: () => nouveauMotDePasse(c),
                'aria-label': `Nouveau mot de passe pour ${c.prenom} ${c.nom}` }, 'Nouveau mot de passe'),
              c.id === moi.id ? null : h('button', { class: 'bouton discret', type: 'button', onclick: () => basculer(c),
                'aria-label': `${c.actif ? 'Désactiver' : 'Réactiver'} le compte de ${c.prenom} ${c.nom}` },
              c.actif ? 'Désactiver' : 'Réactiver'))))))));
    } catch (err) {
      annoncerErreur(err);
    }
  }

  /** Cases à cocher des filières ; aucune case = médecin polyvalent. */
  const casesFilieres = (cochees = []) => h('fieldset', { class: 'roles filieres-medecin' },
    h('legend', {}, 'Filières ', h('span', { class: 'aide' }, 'aucune = polyvalent, il prend le plus urgent de tout le service')),
    FILIERES.map(([code, libelle]) => h('label', {},
      h('input', { type: 'checkbox', name: 'filiere', value: code, checked: cochees.includes(code) }), libelle)));

  function changerFilieres(c) {
    dialogue({
      titre: `Filières du Dr ${c.prenom} ${c.nom}`,
      sousTitre: 'Le médecin reçoit d\'abord les urgences vitales (niveau 1), puis les patients de ses filières. '
        + 'S\'il n\'y en a aucun, il vient en renfort sur le plus urgent du service.',
      libelleValider: 'Enregistrer les filières',
      contenu: [casesFilieres(c.filieres)],
      valider: async (donnees) => {
        const choisies = donnees.getAll('filiere');
        await commande('FILIERES_MEDECIN', c.id, choisies.join(','));
        annoncer(`Filières du Dr ${c.nom} : ${choisies.length ? choisies.map((f) => NOM_FILIERE[f]).join(', ') : 'polyvalent'}.`);
        await chargerComptes();
      },
    });
  }

  function nouveauMotDePasse(c) {
    const champ = h('input', { type: 'text', name: 'mdp', autocomplete: 'off', value: genererMotDePasse(), spellcheck: 'false' });
    dialogue({
      titre: `Nouveau mot de passe pour ${c.prenom} ${c.nom}`,
      sousTitre: 'L\'ancien mot de passe ne peut pas être retrouvé : il est remplacé. Transmettez celui-ci en main propre ; la personne pourra le changer ensuite avec « Mon mot de passe ».',
      libelleValider: 'Remplacer le mot de passe',
      contenu: [
        h('label', { class: 'champ' }, h('span', {}, 'Mot de passe provisoire ', h('span', { class: 'aide' }, '8 caractères minimum')), champ),
        h('button', { class: 'bouton discret', type: 'button', onclick: () => { champ.value = genererMotDePasse(); champ.focus(); } },
          'En proposer un autre'),
      ],
      valider: async () => {
        const mdp = champ.value;
        if (mdp.length < 8) throw new Error('Le mot de passe doit contenir au moins 8 caractères.');
        await commande('REINIT_MDP', c.id, mdp);
        annoncer(`Nouveau mot de passe enregistré pour ${c.login} : ${mdp}`);
        await chargerComptes();
      },
    });
    queueMicrotask(() => champ.select());
  }

  function basculer(c) {
    if (!c.actif) {
      commande('ETAT_COMPTE', c.id, 1)
        .then(() => { annoncer(`Le compte ${c.login} est réactivé.`); return chargerComptes(); })
        .catch(annoncerErreur);
      return;
    }
    dialogue({
      titre: `Désactiver le compte de ${c.prenom} ${c.nom} ?`,
      sousTitre: 'Cette personne ne pourra plus se connecter et ses sessions ouvertes seront fermées. '
        + 'Le compte n\'est pas supprimé : ses actions restent dans le journal et vous pourrez le réactiver.',
      libelleValider: 'Désactiver le compte',
      contenu: [],
      valider: async () => {
        await commande('ETAT_COMPTE', c.id, 0);
        annoncer(`Le compte ${c.login} est désactivé.`);
        await chargerComptes();
      },
    });
  }

  const identifiant = h('input', { type: 'text', name: 'login', autocomplete: 'off', required: true,
    pattern: '[a-zA-Z0-9._-]{3,30}', autocapitalize: 'none', spellcheck: 'false' });
  const mdp = h('input', { type: 'text', name: 'mdp', autocomplete: 'off', required: true, minlength: 8, spellcheck: 'false' });
  const nom = h('input', { type: 'text', name: 'nom', required: true });
  const prenom = h('input', { type: 'text', name: 'prenom', required: true });
  const erreurCompte = h('p', { class: 'message', role: 'alert', hidden: true });
  const blocFilieres = casesFilieres();
  blocFilieres.hidden = true;
  const formCompte = h('form', { class: 'formulaire', novalidate: true },
    h('fieldset', { class: 'roles' }, h('legend', {}, 'Rôle'),
      Object.entries(ROLES).map(([cle, libelle], i) => h('label', {},
        h('input', { type: 'radio', name: 'role', value: cle, checked: i === 0 }), libelle))),
    blocFilieres,
    h('div', { class: 'deux' },
      h('label', { class: 'champ' }, h('span', {}, 'Nom'), nom),
      h('label', { class: 'champ' }, h('span', {}, 'Prénom'), prenom)),
    h('label', { class: 'champ' }, h('span', {}, 'Identifiant ', h('span', { class: 'aide' }, '3 à 30 caractères : lettres, chiffres, point, tiret')), identifiant),
    h('label', { class: 'champ' }, h('span', {}, 'Mot de passe provisoire ', h('span', { class: 'aide' }, 'visible, pour le transmettre')), mdp),
    h('button', { class: 'bouton discret', type: 'button', onclick: () => { mdp.value = genererMotDePasse(); } }, 'Proposer un mot de passe'),
    erreurCompte,
    h('button', { class: 'bouton principal', type: 'submit' }, 'Créer le compte'));

  formCompte.addEventListener('change', (e) => {
    if (e.target.name === 'role') blocFilieres.hidden = e.target.value !== 'MEDECIN';
  });

  formCompte.addEventListener('submit', async (e) => {
    e.preventDefault();
    const donnees = new FormData(formCompte);
    erreurCompte.hidden = true;
    try {
      await commande('CREER_UTILISATEUR', donnees.get('login').trim(), donnees.get('mdp'), donnees.get('role'),
        donnees.get('nom').trim(), donnees.get('prenom').trim(),
        donnees.get('role') === 'MEDECIN' ? donnees.getAll('filiere').join(',') : '');
      annoncer(`Compte « ${donnees.get('login').trim()} » créé. Mot de passe provisoire : ${donnees.get('mdp')}`);
      formCompte.reset();
      blocFilieres.hidden = true;
      mdp.value = genererMotDePasse();
      await chargerComptes();
    } catch (err) {
      erreurCompte.textContent = err.code === 'DEJA_EXISTANT'
        ? 'Cet identifiant est déjà pris. Choisissez-en un autre.' : err.message;
      erreurCompte.hidden = false;
    }
  });

  panneaux.comptes = h('div', { role: 'tabpanel', id: 'panneau-comptes', 'aria-labelledby': 'onglet-comptes', hidden: true },
    h('div', { class: 'grille-admin comptes-grille' },
      h('section', { class: 'volet', 'aria-labelledby': 'titre-liste-comptes' },
        h('header', {}, h('h2', { id: 'titre-liste-comptes' }, 'Comptes du service')),
        zoneComptes),
      h('section', { class: 'volet', 'aria-labelledby': 'titre-compte' },
        h('header', {}, h('h2', { id: 'titre-compte' }, 'Créer un compte')),
        formCompte)));

  // --- Journal ---------------------------------------------------------
  const nombre = h('select', {}, [50, 100, 200, 500].map((n) => h('option', { value: n }, `${n} dernières actions`)));
  nombre.addEventListener('change', () => chargerJournal());
  const zoneJournal = h('div');

  async function chargerJournal() {
    try {
      const [journal, comptes] = await Promise.all([commande('JOURNAL', nombre.value), commande('COMPTES')]);
      const lignes = journal.map(versJournal);
      const noms = Object.fromEntries(comptes.map((c) => [String(c[0]), `${c[4]} ${c[3]} (${c[1]})`]));
      vider(zoneJournal, lignes.length === 0 ? h('p', { class: 'vide' }, 'Aucune action enregistrée.')
        : h('table', { class: 'journal' },
          h('thead', {}, h('tr', {},
            h('th', { scope: 'col' }, 'Date'), h('th', { scope: 'col' }, 'Compte'),
            h('th', { scope: 'col' }, 'Action'), h('th', { scope: 'col' }, 'Détails'))),
          h('tbody', {}, lignes.map((l) => h('tr', {},
            h('td', {}, dateHeure(l.date)),
            h('td', {}, l.utilisateur ? noms[String(l.utilisateur)] ?? `n° ${l.utilisateur}` : 'Système'),
            h('td', { class: 'action' }, ACTIONS[l.action] ?? l.action),
            h('td', {}, l.details))))));
    } catch (err) {
      annoncerErreur(err);
    }
  }

  panneaux.journal = h('div', { role: 'tabpanel', id: 'panneau-journal', 'aria-labelledby': 'onglet-journal', hidden: true },
    h('section', { class: 'volet', 'aria-labelledby': 'titre-journal' },
      h('header', {}, h('h2', { id: 'titre-journal' }, 'Journal des actions'),
        h('label', {}, h('span', { class: 'sr' }, 'Nombre de lignes'), nombre)),
      zoneJournal));

  vider(principal, onglets, panneaux.activite, panneaux.comptes, panneaux.journal);
  choisir('activite');
  mdp.value = genererMotDePasse();

  const actualiser = () => (actif === 'activite' ? chargerActivite() : actif === 'journal' ? chargerJournal()
    : actif === 'comptes' ? chargerComptes() : null);
  return { actualiser, surEvenement: regrouper(actualiser, 400) };
}
