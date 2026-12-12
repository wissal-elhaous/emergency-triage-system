// Poste du médecin : qui appeler maintenant, ses patients en soins, les boxes.

import { commande } from '../api.js';
import { h, vider, heure, duree, annoncer, annoncerErreur, dialogue, regrouper } from '../ui.js';
import { NIVEAUX, CCMU, ORIENTATIONS, NOM_FILIERE, boxPour, versAttente, versBox, versSoin, nomComplet, minutesDepuis } from '../modele.js';
import { rendreFile, resumeFile, situation } from '../file-attente.js';
import { ouvrirDossier } from '../dossier.js';

export function rendreBoxes(boxes) {
  return h('ul', { class: 'boxes', role: 'list' },
    boxes.map((b) => h('li', { class: `box${b.libre ? ' libre' : ''}` },
      h('strong', {}, b.nom, b.filiere ? h('small', { class: 'box-filiere' }, NOM_FILIERE[b.filiere] ?? b.filiere) : ''),
      h('span', {}, b.libre ? 'Libre' : 'Occupé'))));
}

export function ecranMedecin(principal) {
  let file = [];
  let boxes = [];
  let soins = [];
  let appelEnCours = false;
  let mesFilieres = [];          // vide = médecin polyvalent
  let vue = 'miennes';           // salle d'attente : mes filières ou tout le service

  const dansMesFilieres = (p) => p.niveau === 1 || mesFilieres.includes(p.filiere);
  const nomsFilieres = (codes) => codes.map((c) => NOM_FILIERE[c] ?? c).join(', ');

  /** Même règle que le serveur : rouge d'abord, puis mes filières, sinon renfort. */
  function choisirProchain() {
    if (file.length === 0) return null;
    if (mesFilieres.length === 0) return { p: file[0], renfort: false };
    const p = file.find(dansMesFilieres);
    return p ? { p, renfort: false } : { p: file[0], renfort: true };
  }

  const prochain = h('section', { class: 'prochain', 'aria-labelledby': 'titre-prochain', 'aria-live': 'polite' });
  const resume = h('div');
  const bascule = h('div', { class: 'bascule', role: 'group', 'aria-label': 'Patients affichés' });
  const zoneFile = h('div');
  const zoneSoins = h('div');
  const titreSoins = h('h2', { id: 'titre-soins' }, 'Mes patients');
  const zoneBoxes = h('div');
  const titreBoxes = h('h2', { id: 'titre-boxes' }, 'Boxes');

  // --- Prochain patient ------------------------------------------------
  async function appeler() {
    if (appelEnCours) return;
    appelEnCours = true;
    rendreProchain();
    try {
      const [, box, nom, prenom, , niveau] = await commande('APPELER_SUIVANT');
      annoncer(`${nom} ${prenom} : installez le patient en ${box}.`, { niveau: Number(niveau) });
      await actualiser();
    } catch (err) {
      annoncerErreur(err);
      await actualiser();
    } finally {
      appelEnCours = false;
      rendreProchain();
    }
  }

  function rendreProchain() {
    const choix = choisirProchain();
    const p = choix?.p;
    const libres = boxes.filter((b) => b.libre).length;
    if (!p) {
      prochain.className = 'prochain vide-file';
      vider(prochain,
        h('span', { class: 'pastille vide-pastille', 'aria-hidden': 'true' }, '–'),
        h('div', {},
          h('p', { class: 'titre', id: 'titre-prochain' }, 'Prochain patient'),
          h('p', { class: 'nom' }, 'Personne n\'attend'),
          h('p', { class: 'details' }, 'La file se remplira dès qu\'un patient sera trié à l\'accueil.')),
        h('div'));
      return;
    }
    const s = situation(p);
    const n = NIVEAUX[p.niveau];
    const premierLibre = boxPour(boxes, p);
    const bouton = h('button', { class: 'bouton principal', type: 'button', onclick: appeler,
      disabled: !premierLibre || appelEnCours },
    appelEnCours ? 'Appel…' : premierLibre ? `Appeler en ${premierLibre.nom.toLowerCase()}` : 'Aucun box libre');
    prochain.className = `prochain niveau-${p.niveau}`;
    vider(prochain,
      h('span', { class: 'pastille', title: `${n.couleur} : ${n.libelle}` }, p.niveau,
        h('span', { class: 'sr' }, ` ${n.couleur}`)),
      h('div', {},
        h('p', { class: 'titre', id: 'titre-prochain' },
          `Prochain patient · niveau ${p.niveau}${p.filiere ? ` · ${NOM_FILIERE[p.filiere] ?? p.filiere}` : ''}`,
          h('span', { class: 'sr' }, ` ${n.couleur}`)),
        h('p', { class: 'nom' }, nomComplet(p)),
        h('p', { class: 'details' }, p.motif,
          s.retard > 0 ? ` · délai dépassé de ${duree(s.retard)}` : ` · attend depuis ${duree(s.attente)}`),
        choix.renfort ? h('p', { class: 'renfort' },
          `Renfort : aucun patient en ${nomsFilieres(mesFilieres).toLowerCase()} pour l'instant.`) : null),
      h('div', { class: 'appel' }, bouton,
        h('small', {}, !premierLibre
          ? (libres === 0 ? 'Attendez qu\'un box se libère'
            : `Aucun box libre pour la filière ${(NOM_FILIERE[p.filiere] ?? '').toLowerCase()}`)
          : `${libres} box${libres > 1 ? ' libres' : ' libre'} sur ${boxes.length}`),
        h('button', { class: 'bouton discret', type: 'button',
          onclick: () => ouvrirDossier({ patientId: p.patientId, passageId: p.id }) }, 'Voir le dossier')));
  }

  // --- Mes patients ----------------------------------------------------
  function cloturer(p) {
    dialogue({
      titre: `Terminer la prise en charge`,
      sousTitre: `${nomComplet(p)}, ${p.motif.toLowerCase()}`,
      libelleValider: 'Clôturer le passage',
      large: true,
      contenu: [
        h('label', { class: 'champ' },
          h('span', {}, 'Diagnostic de sortie'),
          h('textarea', { name: 'diagnostic', rows: 2, placeholder: 'Exemple : pneumopathie franche lobaire aiguë droite' })),
        h('fieldset', { class: 'choix ccmu' },
          h('legend', {}, 'Classification CCMU'),
          CCMU.map(([code, texte]) => h('label', {},
            h('input', { type: 'radio', name: 'ccmu', value: code, required: true }),
            h('span', { class: 'code' }, code),
            h('span', {}, texte)))),
        h('fieldset', { class: 'choix ligne' },
          h('legend', {}, 'Orientation'),
          ORIENTATIONS.map(([code, texte]) => h('label', {},
            h('input', { type: 'radio', name: 'orientation', value: code, required: true }),
            h('span', {}, texte)))),
      ],
      valider: async (donnees) => {
        const ccmu = donnees.get('ccmu');
        const orientation = donnees.get('orientation');
        const diagnostic = (donnees.get('diagnostic') ?? '').trim();
        if (!diagnostic) throw new Error('Indiquez le diagnostic de sortie.');
        if (!ccmu || !orientation) throw new Error('Choisissez la CCMU et l\'orientation.');
        await commande('CLOTURER', p.id, ccmu, orientation, diagnostic);
        annoncer(`Passage de ${nomComplet(p)} clôturé. Le box est libéré.`);
        await actualiser();
      },
    });
  }

  function rendreSoins() {
    vider(titreSoins, 'Mes patients', soins.length ? h('span', { class: 'compte' }, `(${soins.length})`) : '');
    if (soins.length === 0) {
      vider(zoneSoins, h('p', { class: 'vide' }, 'Aucun patient en soins avec vous.'));
      return;
    }
    vider(zoneSoins, h('ul', { class: 'soins' }, soins.map((p) => h('li', { class: `niveau-${p.niveau}` },
      h('span', { class: 'pastille' }, p.niveau, h('span', { class: 'sr' }, ` ${NIVEAUX[p.niveau].couleur}`)),
      h('div', {},
        h('strong', {}, nomComplet(p)),
        h('span', {}, [boxes.find((b) => String(b.passageId) === String(p.id))?.nom,
          NOM_FILIERE[p.filiere], p.motif].filter(Boolean).join(' · ')),
        h('span', {}, `En soins depuis ${heure(p.depuis)} (${duree(minutesDepuis(p.depuis))})`),
        h('div', { class: 'boutons' },
          h('button', { class: 'bouton', type: 'button',
            onclick: () => ouvrirDossier({ patientId: p.patientId, passageId: p.id, peutObserver: true }) }, 'Dossier'),
          h('button', { class: 'bouton', type: 'button', onclick: () => cloturer(p) }, 'Terminer la prise en charge')))))));
  }

  function rendreLesBoxes() {
    const libres = boxes.filter((b) => b.libre).length;
    vider(titreBoxes, 'Boxes', h('span', { class: 'compte' }, `(${libres} libre${libres > 1 ? 's' : ''} sur ${boxes.length})`));
    vider(zoneBoxes, rendreBoxes(boxes));
  }

  function rendreBascule() {
    if (mesFilieres.length === 0) {
      vider(bascule, h('p', { class: 'aide' }, 'Médecin polyvalent : toutes les filières.'));
      return;
    }
    const miens = file.filter(dansMesFilieres).length;
    const bouton = (cle, texte) => h('button', { type: 'button', 'aria-pressed': String(vue === cle),
      onclick: () => { vue = cle; rendreTout(); } }, texte);
    vider(bascule,
      bouton('miennes', `Mes filières (${miens})`),
      bouton('toutes', `Tout le service (${file.length})`),
      h('span', { class: 'aide' }, nomsFilieres(mesFilieres)));
  }

  function rendreTout() {
    rendreProchain();
    rendreBascule();
    vider(resume, resumeFile(file));
    const affiches = mesFilieres.length && vue === 'miennes' ? file.filter(dansMesFilieres) : file;
    vider(zoneFile, rendreFile(affiches, {
      horsFiliere: mesFilieres.length ? (p) => !dansMesFilieres(p) : null,
      vide: file.length ? 'Aucun patient dans vos filières. Les autres attendent dans « Tout le service ».' : undefined,
      action: (p) => h('button', { class: 'bouton discret', type: 'button', 'aria-label': `Dossier de ${nomComplet(p)}`,
        onclick: () => ouvrirDossier({ patientId: p.patientId, passageId: p.id }) }, 'Dossier'),
    }));
    rendreSoins();
    rendreLesBoxes();
  }

  async function actualiser() {
    try {
      const [f, b, s, m] = await Promise.all([commande('FILE'), commande('BOXES'), commande('MES_PATIENTS'),
        commande('MES_FILIERES')]);
      mesFilieres = m.map((l) => l[0]);
      file = f.map(versAttente);
      boxes = b.map(versBox);
      soins = s.map(versSoin);
      rendreTout();
    } catch (err) {
      annoncerErreur(err);
    }
  }

  vider(principal,
    prochain,
    h('div', { class: 'volets medecin' },
      h('section', { class: 'volet', 'aria-labelledby': 'titre-file' },
        h('header', {}, h('h2', { id: 'titre-file' }, 'Salle d\'attente'), resume),
        bascule,
        zoneFile),
      h('div', { class: 'colonne' },
        h('section', { class: 'volet', 'aria-labelledby': 'titre-soins' }, h('header', {}, titreSoins), zoneSoins),
        h('section', { class: 'volet', 'aria-labelledby': 'titre-boxes' }, h('header', {}, titreBoxes), zoneBoxes))));
  rendreProchain();
  actualiser();
  const temps = setInterval(rendreTout, 30000);

  return {
    actualiser,
    surEvenement: regrouper(actualiser),
    demonter: () => clearInterval(temps),
  };
}
