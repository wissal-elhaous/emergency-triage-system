// Dossier médical d'un patient : fiche permanente, passage en cours, venues précédentes.
// Réservé aux soignants : le serveur refuse ces commandes à l'accueil et à l'administration.

import { commande } from './api.js';
import { h, vider, heure, dateHeure, annoncer, annoncerErreur } from './ui.js';
import {
  NIVEAUX, COUVERTURES, STATUTS, GROUPES_SANGUINS, ORIENTATIONS,
  versDossier, versVenue, versEvaluation, versObservation, libelle, age,
} from './modele.js';

const formatDate = new Intl.DateTimeFormat('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
const jour = (d) => (d ? formatDate.format(d) : '');
const tiret = (v) => (v == null || v === '' ? '–' : v);

function pastille(n) {
  if (!n) return h('span', { class: 'aide' }, '–');
  return h('span', { class: `pastille petite niveau-${n}`, title: NIVEAUX[n].couleur }, n,
    h('span', { class: 'sr' }, ` ${NIVEAUX[n].couleur}`));
}

/**
 * @param patientId     patient dont on ouvre le dossier
 * @param passageId     passage en cours (facultatif)
 * @param peutObserver  vrai pour un médecin : peut écrire une observation
 */
export async function ouvrirDossier({ patientId, passageId, peutObserver = false, surFin }) {
  let donnees;
  try {
    const [d, hist, evals, obs] = await Promise.all([
      commande('DOSSIER', patientId),
      commande('HISTORIQUE', patientId),
      passageId ? commande('EVALUATIONS', passageId) : [],
      passageId ? commande('OBSERVATIONS', passageId) : [],
    ]);
    donnees = { dossier: versDossier(d), venues: hist.map(versVenue), evals: evals.map(versEvaluation),
      obs: obs.map(versObservation) };
  } catch (err) {
    annoncerErreur(err);
    return;
  }
  const { dossier: p, venues } = donnees;
  const enCours = venues.find((v) => v.id === passageId);
  const precedentes = venues.filter((v) => v.id !== passageId);

  const fermer = h('button', { class: 'bouton discret fermer', type: 'button', 'aria-label': 'Fermer le dossier' }, 'Fermer');
  const d = h('dialog', { class: 'dossier', 'aria-labelledby': 'titre-dossier' });
  fermer.addEventListener('click', () => d.close());
  d.addEventListener('close', () => { d.remove(); surFin?.(); });

  // --- En-tête : identité ---------------------------------------------
  const a = age(p.naissance);
  const entete = h('header', { class: 'entete-dossier' },
    h('div', {},
      h('p', { class: 'aide' }, 'Dossier médical'),
      h('h2', { id: 'titre-dossier' }, `${p.nom} ${p.prenom}`),
      h('p', { class: 'identite-dossier' }, [
        p.sexe === 'F' ? 'Femme' : p.sexe === 'M' ? 'Homme' : null,
        a != null ? `${a} ans (né(e) le ${jour(new Date(p.naissance))})` : 'Date de naissance inconnue',
        p.cin ? `CIN ${p.cin}` : null,
        p.couverture ? libelle(COUVERTURES, p.couverture) : 'Couverture non renseignée',
      ].filter(Boolean).join(', '))),
    fermer);

  // --- Alerte allergies ------------------------------------------------
  const alerte = h('div');
  const rendreAlerte = () => vider(alerte, p.allergies
    ? h('p', { class: 'allergie grande' }, h('strong', {}, 'Allergies : '), p.allergies)
    : h('p', { class: 'aide' }, 'Aucune allergie connue.'));
  rendreAlerte();

  // --- Fiche permanente (lecture / modification) ------------------------
  const fiche = h('div');
  function lireFiche() {
    vider(fiche,
      h('dl', { class: 'fiche' },
        h('dt', {}, 'Groupe sanguin'), h('dd', {}, tiret(p.groupe)),
        h('dt', {}, 'Antécédents'), h('dd', {}, tiret(p.antecedents)),
        h('dt', {}, 'Traitements en cours'), h('dd', {}, tiret(p.traitements)),
        h('dt', {}, 'Personne à prévenir'), h('dd', {}, tiret([p.contactNom, p.contactTelephone].filter(Boolean).join(', ')))),
      h('button', { class: 'bouton', type: 'button', onclick: modifierFiche }, 'Modifier les antécédents'));
  }
  function modifierFiche() {
    const groupe = h('select', { name: 'groupe' }, h('option', { value: '' }, 'Inconnu'),
      GROUPES_SANGUINS.map((g) => h('option', { value: g, selected: g === p.groupe }, g)));
    const allergies = h('textarea', { rows: 2 }, p.allergies ?? '');
    const antecedents = h('textarea', { rows: 3 }, p.antecedents ?? '');
    const traitements = h('textarea', { rows: 2 }, p.traitements ?? '');
    const form = h('form', { class: 'formulaire' },
      h('label', { class: 'champ' }, h('span', {}, 'Groupe sanguin'), groupe),
      h('label', { class: 'champ' }, h('span', {}, 'Allergies'), allergies),
      h('label', { class: 'champ' }, h('span', {}, 'Antécédents médicaux et chirurgicaux'), antecedents),
      h('label', { class: 'champ' }, h('span', {}, 'Traitements en cours'), traitements),
      h('div', { class: 'boutons' },
        h('button', { class: 'bouton', type: 'button', onclick: lireFiche }, 'Annuler'),
        h('button', { class: 'bouton principal', type: 'submit' }, 'Enregistrer')));
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      try {
        await commande('ANTECEDENTS', p.id, groupe.value, allergies.value, antecedents.value, traitements.value);
        Object.assign(p, { groupe: groupe.value || null, allergies: allergies.value.trim() || null,
          antecedents: antecedents.value.trim() || null, traitements: traitements.value.trim() || null });
        annoncer('Dossier mis à jour.');
        rendreAlerte();
        lireFiche();
      } catch (err) {
        annoncerErreur(err);
      }
    });
    vider(fiche, form);
    allergies.focus();
  }
  lireFiche();

  // --- Passage en cours -------------------------------------------------
  const sectionPassage = passageId && enCours ? (() => {
    const tableEvals = donnees.evals.length === 0
      ? h('p', { class: 'aide' }, 'Pas encore de tri.')
      : h('div', { class: 'defilement' }, h('table', { class: 'evaluations' },
        h('thead', {}, h('tr', {}, ['Heure', 'Niveau', 'TA', 'FC', 'FR', 'SpO₂', 'T°', 'EVA', 'GCS', 'Glyc.', 'Par']
          .map((t) => h('th', { scope: 'col' }, t)))),
        h('tbody', {}, donnees.evals.flatMap((e) => {
          const k = e.constantes;
          const ligne = h('tr', {},
            h('td', {}, heure(e.date)), h('td', {}, pastille(e.niveau)),
            h('td', {}, k.tas ? `${k.tas}/${tiret(k.tad)}` : '–'), h('td', {}, tiret(k.fc)), h('td', {}, tiret(k.fr)),
            h('td', { class: k.spo2 && k.spo2 < 92 ? 'anormal' : null }, k.spo2 ? `${k.spo2} %` : '–'),
            h('td', { class: k.temp && k.temp >= 38.5 ? 'anormal' : null }, k.temp ? String(k.temp).replace('.', ',') : '–'),
            h('td', {}, tiret(k.douleur)), h('td', { class: k.glasgow && k.glasgow < 14 ? 'anormal' : null }, tiret(k.glasgow)),
            h('td', {}, k.glycemie ? String(k.glycemie).replace('.', ',') : '–'), h('td', {}, tiret(e.auteur)));
          return e.commentaire
            ? [ligne, h('tr', { class: 'commentaire' }, h('td', {}), h('td', { colspan: 10 }, e.commentaire))]
            : [ligne];
        }))));

    const listeObs = h('ol', { class: 'observations' });
    const rendreObs = () => vider(listeObs, donnees.obs.length === 0
      ? h('li', { class: 'aide' }, 'Aucune observation médicale.')
      : donnees.obs.map((o) => h('li', {},
        h('p', { class: 'meta' }, `${dateHeure(o.date)}, ${o.auteur ?? 'médecin'}`),
        h('p', {}, o.texte))));
    rendreObs();

    let formObs = null;
    if (peutObserver && enCours.statut === 'EN_SOINS') {
      const texte = h('textarea', { rows: 3, placeholder: 'Examen clinique, hypothèses, examens demandés, conduite à tenir' });
      formObs = h('form', { class: 'formulaire' },
        h('label', { class: 'champ' }, h('span', {}, 'Nouvelle observation'), texte),
        h('button', { class: 'bouton principal', type: 'submit' }, 'Ajouter l\'observation'));
      formObs.addEventListener('submit', async (e) => {
        e.preventDefault();
        if (!texte.value.trim()) return;
        try {
          await commande('OBSERVER', passageId, texte.value.trim());
          donnees.obs = (await commande('OBSERVATIONS', passageId)).map(versObservation);
          texte.value = '';
          rendreObs();
          annoncer('Observation ajoutée au dossier.');
        } catch (err) {
          annoncerErreur(err);
        }
      });
    }

    return h('section', { class: 'section-dossier', 'aria-labelledby': 'titre-passage' },
      h('h3', { id: 'titre-passage' }, `Passage en cours, arrivé(e) le ${dateHeure(enCours.arrivee)}`),
      h('p', {}, h('strong', {}, 'Motif : '), enCours.motif, '. ', STATUTS[enCours.statut], '.'),
      h('h4', {}, 'Évaluations de tri'), tableEvals,
      h('h4', {}, 'Observations médicales'), listeObs, formObs);
  })() : null;

  // --- Venues précédentes ----------------------------------------------
  const sectionVenues = h('section', { class: 'section-dossier', 'aria-labelledby': 'titre-venues' },
    h('h3', { id: 'titre-venues' }, 'Venues précédentes'),
    precedentes.length === 0 ? h('p', { class: 'aide' }, 'Première venue aux urgences.')
      : h('div', { class: 'defilement' }, h('table', {},
        h('thead', {}, h('tr', {}, ['Date', 'Motif', 'Tri', 'CCMU', 'Diagnostic', 'Orientation']
          .map((t) => h('th', { scope: 'col' }, t)))),
        h('tbody', {}, precedentes.map((v) => h('tr', {},
          h('td', {}, jour(v.arrivee)), h('td', {}, v.motif), h('td', {}, pastille(v.niveau)),
          h('td', {}, tiret(v.ccmu)), h('td', {}, tiret(v.diagnostic)),
          h('td', {}, v.orientation ? libelle(ORIENTATIONS, v.orientation) : tiret(STATUTS[v.statut]))))))));

  d.append(h('div', { class: 'contenu-dossier' },
    entete,
    alerte,
    h('div', { class: 'colonnes-dossier' },
      h('section', { class: 'section-dossier', 'aria-labelledby': 'titre-fiche' },
        h('h3', { id: 'titre-fiche' }, 'Dossier permanent'), fiche),
      h('div', {}, sectionPassage, sectionVenues))));
  document.body.append(d);
  d.showModal();
  fermer.focus();
}
