/**
 * Adds an "Add" tab: fill in the yellow cells and tick Save.
 * Works in the browser and in the Google Sheets phone app.
 * @OnlyCurrentDoc
 */
const ADD = 'Add';
const HOME = 'Home & Grocery';
const TRAVEL = 'Travel - Temple - Misc';
const RAGHU = 'Raghu';

// cells of the form, column B
const FORM = { section: 'B2', date: 'B3', title: 'B4', amount: 'B5', description: 'B6', who: 'B7', sub: 'B8', save: 'B9', status: 'B10' };

function onOpen() {
  if (!SpreadsheetApp.getActive().getSheetByName(ADD)) createForm();
  SpreadsheetApp.getUi().createMenu('Finances').addItem('Save entry', 'saveEntry').addToUi();
}

/** Saves the form from the menu, which doesn't depend on the checkbox. */
function saveEntry() {
  save(SpreadsheetApp.getActive().getSheetByName(ADD), false);
}

// Only one save at a time, and several triggers may ask for the same one.
function save(sheet, onlyIfTicked) {
  const lock = LockService.getDocumentLock();
  lock.waitLock(10000);
  try {
    const box = sheet.getRange(FORM.save);
    if (onlyIfTicked && box.getValue() !== true) return;
    const status = sheet.getRange(FORM.status);
    status.setValue('Saving…');
    SpreadsheetApp.flush();
    try {
      status.setValue(addEntry(sheet));
    } catch (error) {
      status.setValue('Not saved: ' + error.message);
    }
    box.setValue(false);
    SpreadsheetApp.flush();
  } finally {
    lock.releaseLock();
  }
}

function createForm() {
  const book = SpreadsheetApp.getActive();
  const sheet = book.insertSheet(ADD, 0);
  sheet.getRange('A1:B1').setValues([['New entry', '']]).setFontWeight('bold').setFontSize(14);
  sheet.getRange('A2:A10').setValues([
    ['Section'], ['Date (empty = today)'], ['Title'], ['Amount'], ['Description'],
    ['Who (Travel only)'], ['Sub category (Travel only)'], ['Save'], ['']
  ]).setFontWeight('bold');
  sheet.getRange('B2:B8').setBackground('#fff2cc');
  sheet.getRange(FORM.section).setValue(HOME).setDataValidation(
    SpreadsheetApp.newDataValidation().requireValueInList([HOME, TRAVEL, RAGHU], true).build());
  sheet.getRange(FORM.date).setNumberFormat('d-mmm-yy').setDataValidation(
    SpreadsheetApp.newDataValidation().requireDate().build());
  sheet.getRange(FORM.sub).setDataValidation(SpreadsheetApp.newDataValidation()
    .requireValueInRange(book.getSheetByName('Categories').getRange('A2:A50'), true).build());
  sheet.getRange(FORM.save).insertCheckboxes();
  sheet.setColumnWidth(1, 190).setColumnWidth(2, 260);
}

// Google keeps only two edit events waiting, so the one for ticking Save can be lost after
// quick typing. Every run therefore looks at the box itself, not at what was edited.
function onEdit(e) {
  const sheet = e.range.getSheet();
  if (sheet.getName() === ADD) save(sheet, true);
}

// catches a tick which no edit event picked up, as soon as another cell is selected
function onSelectionChange(e) {
  const sheet = e.range.getSheet();
  if (sheet.getName() === ADD && sheet.getRange(FORM.save).getValue() === true) save(sheet, true);
}

function addEntry(form) {
  const get = key => form.getRange(FORM[key]).getValue();
  const section = get('section');
  const title = String(get('title')).trim();
  const amount = get('amount');
  if (typeof amount !== 'number') throw new Error('enter the amount as a number');
  if (!title) throw new Error('enter a title');
  const date = get('date') || today();
  const description = get('description');

  const rows = {
    [HOME]: [date, title, amount, description],
    [TRAVEL]: [date, get('who'), get('sub') || 'Misc', title, amount, description],
    [RAGHU]: [date, title, amount, description],
  };
  const values = rows[section];
  if (!values) throw new Error('choose a section');

  const target = SpreadsheetApp.getActive().getSheetByName(section);
  const row = nextRow(target, values.length);
  target.getRange(row, 1, 1, values.length).setValues([values]);
  target.getRange(row, 1).setNumberFormat('d-mmm-yy');
  // keep the section, so several entries can be added one after another
  form.getRange('B3:B8').clearContent();
  return 'Added "' + title + '" (' + amount + ') to ' + section + ', row ' + row;
}

/** The row below the last one with anything entered; data starts in row 3. */
function nextRow(sheet, width) {
  const values = sheet.getRange(3, 1, sheet.getMaxRows() - 2, width).getValues();
  let last = values.length - 1;
  while (last >= 0 && values[last].every(value => value === '')) last--;
  return last + 4;
}

/** Today as text, which the sheet reads as a date. */
function today() {
  // a sheet converted from Excel may have no time zone of its own
  const zone = SpreadsheetApp.getActive().getSpreadsheetTimeZone() || Session.getScriptTimeZone();
  return Utilities.formatDate(new Date(), String(zone || 'Asia/Kolkata'), 'yyyy-MM-dd');
}
