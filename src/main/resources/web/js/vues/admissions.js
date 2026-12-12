// Poste de l'accueil administratif : enregistrer l'identité, les coordonnées et la couverture.
// Aucune information médicale ici : ni niveau de tri, ni dossier (secret médical).

import { commande } from '../api.js';
import { h, vider, heure, annoncer, annoncerErreur, regrouper } from '../ui.js';
import {
  COUVERTURES, MODES_ARRIVEE, STATUTS, versArrivee, versPatientConnu, nomComplet, libelle, age,
} from '../modele.js';

const champ = (libelleTexte, controle, aide) => h('label', { class: 'champ' },
  h('span', {}, libelleTexte, aide ? [' ', h('span', { class: 'aide' }, aide)] : ''), controle);

const options = (liste, vide) => [vide ? h('option', { value: '' }, vide) : null,
  ...liste.map(([code, texte]) => h('option', { value: code }, texte))];

export function ecranAdmissions(principal) {
  let patientConnu = null;      // patient retrouvé par la recherche
  let arrivees = [];

  // --- Champs ----------------------------------------------------------
  const f = {
    nom: h('input', { type: 'text', name: 'nom', autocomplete: 'off' }),
    prenom: h('input', { type: 'text', name: 'prenom', autocomplete: 'off' }),
    naissance: h('input', { type: 'date', name: 'naissance', max: new Date().toISOString().slice(0, 10) }),
    sexe: h('select', { name: 'sexe' }, options([['F', 'Femme'], ['M', 'Homme'], ['X', 'Autre']], 'Non précisé')),
    cin: h('input', { type: 'text', name: 'cin', autocomplete: 'off', placeholder: 'BK123456', autocapitalize: 'characters' }),
    telephone: h('input', { type: 'tel', name: 'telephone', autocomplete: 'off', placeholder: '06…' }),
    adresse: h('input', { type: 'text', name: 'adresse', autocomplete: 'off' }),
    contactNom: h('input', { type: 'text', name: 'contactNom', autocomplete: 'off' }),
    contactTel: h('input', { type: 'tel', name: 'contactTel', autocomplete: 'off' }),
    couverture: h('select', { name: 'couverture' }, options(COUVERTURES, 'Non renseignée')),
    numero: h('input', { type: 'text', name: 'numero', autocomplete: 'off' }),
    mode: h('select', { name: 'mode' }, options(MODES_ARRIVEE)),
    motif: h('textarea', { name: 'motif', rows: 2, placeholder: 'Ce que dit le patient ou son accompagnant' }),
  };
  const identite = [f.nom, f.prenom, f.naissance, f.sexe];

  // --- Recherche d'un patient déjà venu ---------------------------------
  const recherche = h('input', { type: 'search', placeholder: 'Nom, CIN ou téléphone', autocomplete: 'off',
    'aria-describedby': 'aide-recherche' });
  const resultats = h('div', { class: 'resultats', 'aria-live': 'polite' });
  const bandeauConnu = h('div', { class: 'patient-connu', hidden: true });

  const chercher = regrouper(async () => {
    const texte = recherche.value.trim();
    if (texte.length < 2) {
      vider(resultats);
      return;
    }
    try {
      const trouves = (await commande('RECHERCHE_PATIENT', texte)).map(versPatientConnu);
      vider(resultats, trouves.length === 0
        ? h('p', { class: 'aide' }, 'Aucun patient trouvé : enregistrez un nouveau patient.')
        : h('ul', { class: 'liste-resultats' }, trouves.map((p) => h('li', {},
          h('button', { type: 'button', class: 'resultat', onclick: () => reprendre(p) },
            h('strong', {}, nomComplet(p)),
            h('span', {}, [p.naissance ? `${age(p.naissance)} ans` : null, p.cin, p.telephone]
              .filter(Boolean).join(', ') || 'Aucune autre information'))))));
    } catch (err) {
      annoncerErreur(err);
    }
  }, 250);
  recherche.addEventListener('input', chercher);

  function reprendre(p) {
    patientConnu = p;
    f.nom.value = p.nom;
    f.prenom.value = p.prenom;
    f.naissance.value = p.naissance ?? '';
    f.sexe.value = p.sexe ?? '';
    f.cin.value = p.cin ?? '';
    f.telephone.value = p.telephone ?? '';
    f.adresse.value = p.adresse ?? '';
    f.contactNom.value = p.contactNom ?? '';
    f.contactTel.value = p.contactTelephone ?? '';
    f.couverture.value = p.couverture ?? '';
    f.numero.value = p.numeroCouverture ?? '';
    identite.forEach((c) => { c.disabled = true; });
    vider(bandeauConnu,
      h('p', {}, h('strong', {}, `${nomComplet(p)} est déjà venu(e).`),
        ' Sa fiche est reprise : vérifiez les coordonnées et la couverture.'),
      h('button', { type: 'button', class: 'bouton discret', onclick: oublier }, 'Nouveau patient'));
    bandeauConnu.hidden = false;
    vider(resultats);
    recherche.value = '';
    f.motif.focus();
  }

  function oublier() {
    patientConnu = null;
    formulaire.reset();
    identite.forEach((c) => { c.disabled = false; });
    bandeauConnu.hidden = true;
    f.nom.focus();
  }

  // --- Enregistrement --------------------------------------------------
  const erreur = h('p', { class: 'message', role: 'alert', hidden: true });
  const bouton = h('button', { class: 'bouton principal', type: 'submit' }, 'Enregistrer l\'arrivée');

  const formulaire = h('form', { class: 'formulaire admission', novalidate: true },
    h('fieldset', {}, h('legend', {}, 'Identité'),
      h('div', { class: 'deux' }, champ('Nom', f.nom), champ('Prénom', f.prenom)),
      h('div', { class: 'trois' }, champ('Date de naissance', f.naissance), champ('Sexe', f.sexe), champ('CIN', f.cin))),
    h('fieldset', {}, h('legend', {}, 'Coordonnées'),
      h('div', { class: 'deux' }, champ('Téléphone', f.telephone), champ('Adresse', f.adresse)),
      h('div', { class: 'deux' }, champ('Personne à prévenir', f.contactNom), champ('Son téléphone', f.contactTel))),
    h('fieldset', {}, h('legend', {}, 'Couverture médicale'),
      h('div', { class: 'deux' }, champ('Régime', f.couverture), champ('N° d\'immatriculation', f.numero))),
    h('fieldset', {}, h('legend', {}, 'Arrivée'),
      champ('Mode d\'arrivée', f.mode),
      champ('Motif de venue', f.motif, 'le tri sera fait par l\'infirmier(ère)')),
    erreur,
    bouton);

  formulaire.addEventListener('submit', async (e) => {
    e.preventDefault();
    const manquants = [[f.nom, 'le nom'], [f.prenom, 'le prénom'], [f.motif, 'le motif de venue']]
      .filter(([c]) => !c.value.trim());
    [f.nom, f.prenom, f.motif, f.cin].forEach((c) => c.removeAttribute('aria-invalid'));
    if (manquants.length > 0) {
      manquants.forEach(([c]) => c.setAttribute('aria-invalid', 'true'));
      erreur.textContent = `Renseignez ${manquants.map((m) => m[1]).join(', ')}.`;
      erreur.hidden = false;
      manquants[0][0].focus();
      return;
    }
    const cin = f.cin.value.replace(/\s/g, '').toUpperCase();
    if (cin && !/^[A-Z]{1,2}[0-9]{3,8}$/.test(cin)) {
      f.cin.setAttribute('aria-invalid', 'true');
      erreur.textContent = 'La CIN doit comporter 1 ou 2 lettres suivies de chiffres, par exemple BK123456.';
      erreur.hidden = false;
      f.cin.focus();
      return;
    }
    erreur.hidden = true;
    bouton.disabled = true;
    try {
      const [numero] = await commande('ARRIVEE', f.nom.value.trim(), f.prenom.value.trim(), f.naissance.value, f.sexe.value,
        f.motif.value.trim(), cin, f.telephone.value, f.adresse.value, f.contactNom.value, f.contactTel.value,
        f.couverture.value, f.numero.value, f.mode.value, patientConnu ? patientConnu.id : '');
      annoncer(`${f.nom.value.trim().toUpperCase()} ${f.prenom.value.trim()} est admis(e) : ticket N° ${numero}. `
        + 'Remettez-lui ce numéro, il s\'affichera à l\'écran de la salle d\'attente.');
      oublier();
      await charger();
    } catch (err) {
      erreur.textContent = err.message;
      erreur.hidden = false;
    } finally {
      bouton.disabled = false;
    }
  });

  // --- Arrivées du jour ------------------------------------------------
  const resume = h('div');
  const liste = h('div');
  const titreArrivees = h('h2', { id: 'titre-arrivees' }, 'Arrivées du jour');

  function rendre() {
    const compte = (s) => arrivees.filter((a) => a.statut === s).length;
    vider(titreArrivees, 'Arrivées du jour', h('span', { class: 'compte' }, `(${arrivees.length})`));
    vider(resume, h('p', { class: 'resume' }, arrivees.length === 0 ? 'Aucune arrivée aujourd\'hui'
      : `${arrivees.length} arrivée${arrivees.length > 1 ? 's' : ''} aujourd'hui, dont ${compte('ATTENTE_TRI')} en attente de tri`));
    vider(liste, arrivees.length === 0 ? h('p', { class: 'vide' }, 'Les patients enregistrés aujourd\'hui apparaîtront ici.')
      : h('ul', { class: 'arrivees' }, arrivees.map((a) => h('li', {},
        h('span', { class: 'heure' }, heure(a.arrivee)),
        h('div', {}, h('strong', {}, nomComplet(a)),
          h('span', {}, `Ticket N° ${a.id} · ${a.mode ? libelle(MODES_ARRIVEE, a.mode) : 'mode non précisé'}`)),
        h('span', { class: `statut statut-${a.statut.toLowerCase()}` }, STATUTS[a.statut])))));
  }

  async function charger() {
    try {
      arrivees = (await commande('ARRIVEES_JOUR')).map(versArrivee);
      rendre();
    } catch (err) {
      annoncerErreur(err);
    }
  }

  vider(principal,
    h('div', { class: 'volets admissions' },
      h('section', { class: 'volet', 'aria-labelledby': 'titre-admission' },
        h('header', {}, h('h2', { id: 'titre-admission' }, 'Admission d\'un patient')),
        h('div', { class: 'recherche' },
          h('label', { class: 'champ' }, h('span', {}, 'Rechercher un patient connu (nom, prénom ou CIN)'), recherche),
          h('p', { class: 'aide', id: 'aide-recherche' }, 'Retrouvez sa fiche pour éviter de créer un doublon.'),
          resultats),
        bandeauConnu,
        formulaire),
      h('section', { class: 'volet', 'aria-labelledby': 'titre-arrivees' },
        h('header', {}, titreArrivees, resume),
        liste)));

  charger();
  queueMicrotask(() => recherche.focus());
  return { actualiser: charger, surEvenement: regrouper(charger) };
}
