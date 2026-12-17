const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const ts = require('typescript');
const Module = require('node:module');
const path = require('node:path');
const filename = path.resolve(__dirname, '../lib/questions.ts');
const source = new Module(filename, module);
source._compile(ts.transpileModule(fs.readFileSync(filename, 'utf8'), { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText, filename);
const { QUESTIONS, onboardingQuestions, dislikeQuestions, selectAnswer } = source.exports;
const ids = (answers, layout = 'separates') => dislikeQuestions(answers, layout).map(q => q.id);
test('gender is single-choice before occasion, including conditional flows', () => {
  for (const layout of ['Dress', 'Top + trousers', 'Top + skirt']) {
    const [gender, occasion] = onboardingQuestions({ layout: [layout] });
    assert.equal(gender.id, 'gender');
    assert.equal(occasion.id, 'occasion');
    assert.ok(gender.options.some(o => o.id === 'Prefer not to say'));
    assert.deepEqual(selectAnswer(['Female'], 'Male', gender.multi), ['Male']);
  }
});
test('eight required questions and conditional garment and exact color questions', () => {
  assert.equal(QUESTIONS.length, 8);
  assert.ok(!onboardingQuestions({}).some(q => q.id === 'dressLength'));
  assert.ok(onboardingQuestions({ layout: ['Dress'] }).some(q => q.id === 'dressLength'));
  assert.ok(onboardingQuestions({ layout: ['Top + trousers'] }).some(q => q.id === 'trouserType'));
  assert.ok(onboardingQuestions({ palette: ['Choose a specific catalog color'] }).some(q => q.id === 'catalogColor'));
});
test('None is exclusive and subsequent selections clear None', () => {
  assert.deepEqual(selectAnswer(['Sheer fabric'], 'None', true), ['None']);
  assert.deepEqual(selectAnswer(['None'], 'Cropped tops', true), ['Cropped tops']);
});
test('each dislike reason opens its matching branch', () => {
  const branches = { 'Top style': 'topDetail', 'Bottom / dress style': 'bottomType', 'Color': 'palette', 'Pattern': 'pattern', 'Material / surface': 'material', 'Overall combination': 'combination', 'Not right for the occasion': 'occasionAdjustment' };
  for (const [reason, id] of Object.entries(branches)) assert.ok(ids({ reason: [reason] }).includes(id), reason);
  assert.ok(!ids({ reason: ['Material / surface'] }).includes('topDetail'));
});
test('top detail follows selected branch; unsupported short sleeves are absent', () => {
  const answers = { reason: ['Top style'], topDetail: ['Prefer sleeves / no sleeves'] };
  assert.ok(ids(answers).includes('sleeves'));
  assert.ok(!ids(answers).includes('topType'));
  assert.deepEqual(dislikeQuestions(answers, 'separates').find(q => q.id === 'sleeves').options.map(o => o.label), ['Long sleeves', 'Sleeveless', 'No preference']);
});
test('dress layout omits missing top and bottom controls', () => {
  const qs = dislikeQuestions({ reason: ['Bottom / dress style'] }, 'dress');
  assert.ok(qs.some(q => q.id === 'length'));
  assert.ok(!qs.some(q => q.id === 'bottomType' || q.id === 'keep'));
  assert.ok(!qs[0].options.some(o => o.label === 'Top style'));
});
