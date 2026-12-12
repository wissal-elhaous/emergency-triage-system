// Poste de l'infirmier(ère) organisateur(trice) de l'accueil (IOA) : évaluer et trier les patients
// enregistrés par l'accueil administratif, surveiller la salle d'attente, consulter le dossier.

import { commande } from '../api.js';
import { h, vider, heure, duree, annoncer, annoncerErreur, dialogue, regrouper } from '../ui.js';
import { NIVEAUX, versATrier, versAttente, nomComplet, minutesDepuis } from '../modele.js';
import { rendreFile, resumeFile } from '../file-attente.js';
import { ouvrirTri, panneauTri } from '../tri.js';
import { situation } from '../file-attente.js';
import { ouvrirDossier } from '../dossier.js';
import { maintenant as horlogeServeur } from '../horloge.js';

export function ecranAccueil(principal, utilisateur, { alerte } = {}) {
  let aTrier = [];
  let file = [];
  let choisi = null;
  let nettoyerAlerte = () => {};          // id du patient à trier sélectionné (raccourcis 1 à 5)

  // --- Nouvelle arrivée ------------------------------------------------
  const nom = h('input', { type: 'text', name: 'nom', autocomplete: 'off', required: true });
  const prenom = h('input', { type: 'text', name: 'prenom', autocomplete: 'off', required: true });
  const naissance = h('input', { type: 'date', name: 'naissance', max: horlogeServeur().toISOString().slice(0, 10) });
  const sexe = h('select', { name: 'sexe' },
    h('option', { value: '' }, 'Non précisé'), h('option', { value: 'F' }, 'Femme'),
    h('option', { value: 'M' }, 'Homme'), h('option', { value: 'X' }, 'Autre'));
  const motif = h('textarea', { name: 'motif', rows: 3, required: true,
    placeholder: 'Ce qui amène le patient, en quelques mots' });
  const erreurArrivee = h('p', { class: 'message', role: 'alert', hidden: true });
  const boutonArrivee = h('button', { class: 'bouton principal', type: 'submit' }, 'Enregistrer l\'arrivée');

  const formulaire = h('form', { class: 'formulaire', novalidate: true },
    h('div', { class: 'deux' },
      h('label', { class: 'champ' }, h('span', {}, 'Nom'), nom),
      h('label', { class: 'champ' }, h('span', {}, 'Prénom'), prenom)),
    h('div', { class: 'deux' },
      h('label', { class: 'champ' }, h('span', {}, 'Date de naissance'), naissance),
      h('label', { class: 'champ' }, h('span', {}, 'Sexe'), sexe)),
    h('label', { class: 'champ' }, h('span', {}, 'Motif de venue'), motif),
    erreurArrivee,
    boutonArrivee);

  formulaire.addEventListener('submit', async (e) => {
    e.preventDefault();
    const manquants = [[nom, 'le nom'], [prenom, 'le prénom'], [motif, 'le motif']]
      .filter(([champ]) => !champ.value.trim());
    [nom, prenom, motif].forEach((c) => c.removeAttribute('aria-invalid'));
    if (manquants.length > 0) {
      manquants.forEach(([champ]) => champ.setAttribute('aria-invalid', 'true'));
      erreurArrivee.textContent = `Renseignez ${manquants.map((m) => m[1]).join(', ')}.`;
      erreurArrivee.hidden = false;
      manquants[0][0].focus();
      return;
    }
    erreurArrivee.hidden = true;
    boutonArrivee.disabled = true;
    try {
      const [id] = await commande('ARRIVEE', nom.value.trim(), prenom.value.trim(), naissance.value,
        sexe.value, motif.value.trim());
      annoncer(`${nom.value.trim().toUpperCase()} ${prenom.value.trim()} est enregistré(e). À trier.`);
      formulaire.reset();
      choisi = Number(id);
      await chargerATrier();
      nom.focus();
    } catch (err) {
      erreurArrivee.textContent = err.message;
      erreurArrivee.hidden = false;
    } finally {
      boutonArrivee.disabled = false;
    }
  });

  // --- Patients à trier ------------------------------------------------
  const titreATrier = h('h2', { id: 'titre-a-trier' }, 'À trier');
  const zoneATrier = h('div');
  const zoneTri = h('div');
  let panneauPour = null;     // patient affiché dans le formulaire de tri (évite d'effacer une saisie en cours)

  function rendreAlerte() {
    if (!alerte) return;
    const maintenant = horlogeServeur();
    const enRetard = file.filter((p) => situation(p, maintenant).retard > 0).length;
    alerte.hidden = aTrier.length === 0 && enRetard === 0;
    alerte.textContent = `Alerte · ${aTrier.length} patient${aTrier.length > 1 ? 's' : ''} à trier · `
      + `${enRetard} patient${enRetard > 1 ? 's' : ''} en retard dans la file`;
  }

  function rendrePanneau() {
    const p = aTrier.find((x) => x.id === choisi);
    if (!p) {
      panneauPour = null;
      vider(zoneTri, h('section', { class: 'volet' }, h('h2', {}, 'Aucun patient à trier'),
        h('p', { class: 'aide' }, 'Les patients enregistrés par l\'accueil apparaîtront à gauche.')));
      return;
    }
    if (panneauPour === p.id) return;
    panneauPour = p.id;
    const panneau = panneauTri(p, () => { choisi = null; panneauPour = null; recharger(); });
    vider(zoneTri, panneau.element);
  }

  function rendreATrier() {
    vider(titreATrier, 'À trier', h('span', { class: 'compte' }, `(${aTrier.length})`));
    if (aTrier.length === 0) {
      vider(zoneATrier, h('p', { class: 'vide' }, 'Aucun patient en attente de tri.'));
    } else {
      if (!aTrier.some((p) => p.id === choisi)) choisi = aTrier[0].id;
      const maintenant = horlogeServeur();
      vider(zoneATrier, h('ul', { class: 'a-trier', 'aria-labelledby': 'titre-a-trier' },
        aTrier.map((p) => h('li', {},
          h('button', { type: 'button', 'aria-pressed': String(p.id === choisi),
            onclick: () => { choisi = p.id; rendreATrier(); zoneTri.querySelector('input')?.focus(); } },
          h('span', { class: 'pastille inconnu', 'aria-hidden': 'true' }, '?'),
          h('span', {},
            h('strong', {}, nomComplet(p)),
            h('span', { class: 'sous' }, `${p.motif} · arrivée ${heure(p.arrivee)} (${duree(minutesDepuis(p.arrivee, maintenant))})`)))))));
    }
    rendrePanneau();
    rendreAlerte();
  }

  async function chargerATrier() {
    try {
      aTrier = (await commande('A_TRIER')).map(versATrier);
      rendreATrier();
    } catch (err) {
      annoncerErreur(err);
    }
  }

  // --- Salle d'attente -------------------------------------------------
  const resume = h('div');
  const zoneFile = h('div');

  const recharger = () => Promise.all([chargerATrier(), chargerFile()]);

  function rendreFileAttente() {
    const focusId = document.activeElement?.closest?.('.file li')?.dataset.id;
    vider(resume, resumeFile(file));
    rendreAlerte();
    vider(zoneFile, rendreFile(file, {
      action: (p) => [
        h('button', { class: 'bouton discret', type: 'button', 'aria-label': `Dossier de ${nomComplet(p)}`,
          onclick: () => ouvrirDossier({ patientId: p.patientId, passageId: p.id }) }, 'Dossier'),
        h('button', { class: 'bouton discret', type: 'button', 'aria-label': `Re-trier ${nomComplet(p)}`,
          onclick: () => ouvrirTri(p, 'RETRIER', recharger) }, 'Re-trier'),
      ],
    }));
    if (focusId) zoneFile.querySelector(`li[data-id="${focusId}"] button`)?.focus();
  }

  async function chargerFile() {
    try {
      file = (await commande('FILE')).map(versAttente);
      rendreFileAttente();
    } catch (err) {
      annoncerErreur(err);
    }
  }

  // --- Mise en page ----------------------------------------------------
  vider(principal,
    h('div', { class: 'volets ioa' },
      h('div', { class: 'colonne' },
        h('section', { class: 'volet', 'aria-labelledby': 'titre-a-trier' },
          h('header', {}, titreATrier),
          zoneATrier),
        h('details', { class: 'volet urgence-directe' },
          h('summary', {}, h('span', { class: 'titre-details' }, 'Arrivée directe à l\'IOA'),
            h('span', { class: 'aide' }, 'Urgence vitale, ou accueil fermé. L\'accueil complètera la fiche ensuite.')),
          formulaire)),
      zoneTri),
    h('section', { class: 'volet attente-large', 'aria-labelledby': 'titre-file' },
      h('header', {}, h('h2', { id: 'titre-file' }, 'Salle d\'attente'), resume),
      zoneFile));

  const actualiser = () => Promise.all([chargerATrier(), chargerFile()]);
  actualiser();
  const temps = setInterval(() => { rendreFileAttente(); rendreATrier(); }, 30000);
  nettoyerAlerte = () => { if (alerte) alerte.hidden = true; };

  return {
    actualiser,
    surEvenement: regrouper(actualiser),
    demonter: () => { clearInterval(temps); nettoyerAlerte(); },
  };
}
