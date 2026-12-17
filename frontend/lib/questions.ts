/* Questionnaire synced with Clothing_Dislike_Follow_Up_Scenarios, 2026-12-03.
 * Catalog attributes are intent until a garment-level recommendation API exists. */
export interface QuestionOption { id: string; label: string; emoji?: string }
export interface OnboardingQuestion {
  id: string; title: string; subtitle?: string; options: QuestionOption[]; multi?: boolean;
}
export const options = (...labels: string[]): QuestionOption[] => labels.map(label => ({ id: label, label }));
export const question = (id: string, title: string, labels: string[], multi = false): OnboardingQuestion => ({ id, title, options: options(...labels), multi });
export const AGE_OPTIONS = options("Under 18", "18 – 24", "25 – 34", "35 – 44", "45+");
export const COLORS = ["beige", "black", "blue", "brown", "gray", "green", "orange", "pink", "purple", "red", "white", "yellow"];
export const PALETTES = ["Light neutrals", "Dark neutrals", "Warm tones", "Cool tones", "Accent color", "Choose a specific catalog color", "No preference"];
export const PATTERNS = ["Solid", "Stripes", "Plaid", "Floral", "Graphic", "Other print", "No preference"];
export const FITS = ["Fitted", "Regular", "Loose and comfortable", "No preference"];
export const TOPS = ["Blouse", "Button-Down", "Tank", "Top", "Tee", "Sweater", "Flannel", "Hoodie", "Henley", "Jersey", "Turtleneck", "Halter"];
export const TROUSERS = ["Joggers", "Sweatpants", "Jeggings", "Leggings", "Culottes", "Gauchos", "Jodhpurs", "Capris"];
export const MATERIALS = ["Denim", "Cotton", "Knit texture", "No preference"];
export const QUESTIONS = [
  question("gender", "What is your gender?", ["Female", "Male", "Non-binary", "Other", "Prefer not to say"]),
  question("occasion", "Which occasion are you dressing for?", ["School", "Work", "Street / casual outing", "Date", "Party"]),
  question("layout", "What would you like your outfit to include?", ["Top + trousers", "Top + skirt", "Dress", "Let the system choose"]),
  question("style", "How would you like to look today?", ["Simple and easy to wear", "Elegant", "Active", "Edgy", "Soft / gentle", "No preference"]),
  question("fit", "What fit do you prefer?", FITS),
  question("palette", "What color palette would you like?", PALETTES),
  question("pattern", "What patterns do you like?", PATTERNS),
  question("avoids", "Are there any details you want to avoid in this outfit?", ["Sleeveless tops", "Cropped tops", "Short bottoms", "Tight-fitting clothes", "Sheer fabric", "None"], true),
];
export function onboardingQuestions(answers: Record<string, string[]>): OnboardingQuestion[] {
  return QUESTIONS.flatMap(q => {
    if (q.id === "layout" && answers.layout?.[0] === "Top + trousers") return [q, question("trouserType", "Which type of trousers would you prefer?", ["Jeans", "Chinos", "Other available trouser types", "No preference"]),
      ...(answers.trouserType?.[0] === "Other available trouser types" ? [question("trouserCategory", "Which trouser type would you prefer?", TROUSERS)] : [])];
    if (q.id === "layout" && answers.layout?.[0] === "Dress") return [q, question("dressLength", "What dress length would you prefer?", ["Mini", "Midi", "Maxi", "No preference"])];
    if (q.id === "palette" && answers.palette?.[0] === "Choose a specific catalog color") return [q, question("catalogColor", "Which catalog color would you prefer?", COLORS)];
    return [q];
  });
}
export function selectAnswer(current: string[], option: string, multi = false): string[] {
  if (!multi || option === "None") return [option];
  return current.includes(option) ? current.filter(v => v !== option) : [...current.filter(v => v !== "None"), option];
}
export type FeedbackAnswers = Record<string, string[]>;
export type OutfitLayout = "separates" | "dress";
export function dislikeQuestions(a: FeedbackAnswers, layout: OutfitLayout): OnboardingQuestion[] {
  const value = (id: string) => a[id]?.[0];
  const dress = layout === "dress";
  const result = [question("reason", "What do you dislike about this outfit?", [
    ...(!dress ? ["Top style", "Reject only this pairing"] : []), "Bottom / dress style", "Color", "Pattern", "Material / surface", "Overall combination", "Not right for the occasion",
  ])];
  const add = (id: string, title: string, labels: string[]) => result.push(question(id, title, labels));
  const palette = () => {
    add("palette", "What color direction would you prefer?", PALETTES);
    if (value("palette") === "Choose a specific catalog color") add("catalogColor", "Which catalog color would you prefer?", COLORS);
  };
  const pattern = () => add("pattern", "What pattern would you prefer?", PATTERNS);
  const top = () => {
    add("topDetail", "What would you like to change about the top?", ["Change top type", "Prefer a different fit", "Prefer sleeves / no sleeves", "Prefer a longer / less cropped top"]);
    switch (value("topDetail")) {
      case "Change top type": add("topType", "Which top type would you prefer?", TOPS); break;
      case "Prefer a different fit": add("fit", "What fit would you prefer for the top?", FITS); break;
      case "Prefer sleeves / no sleeves": add("sleeves", "What sleeve style would you prefer for the top?", ["Long sleeves", "Sleeveless", "No preference"]); break;
      case "Prefer a longer / less cropped top": add("crop", "What crop detail would you prefer?", ["Avoid crop / cropped details", "No preference"]); break;
    }
  };
  const bottom = () => {
    if (dress) add("length", "What dress length would you prefer?", ["Mini", "Midi", "Maxi", "No preference"]);
    else {
      add("bottomType", "Which type of bottom would you prefer?", ["Jeans", "Chinos", "Other trouser types", "Skirt", "Shorts", "Keep current type"]);
      if (value("bottomType") === "Other trouser types") add("trousers", "Which trouser type would you prefer?", TROUSERS);
      if (value("bottomType") === "Skirt") add("length", "What skirt length would you prefer?", ["Mini", "Midi", "Maxi", "No preference"]);
    }
  };
  const keep = () => add("keep", "Which item would you like to keep?", dress ? ["Keep no item"] : ["Keep the top", "Keep the trousers / skirt", "Keep no item"]);
  const scope = () => add("scope", "Which part would you like to change?", dress ? ["Dress"] : ["Top", "Bottom", "Whole outfit"]);
  switch (value("reason")) {
    case "Top style": top(); keep(); palette(); pattern(); break;
    case "Bottom / dress style": bottom(); if (!dress) keep(); palette(); pattern(); break;
    case "Color": scope(); palette(); pattern(); if (!dress) keep(); break;
    case "Pattern": scope(); pattern(); palette(); if (!dress) keep(); break;
    case "Material / surface":
      add("scope", "Which garment would you like to change?", dress ? ["Dress"] : ["Top", "Bottom"]);
      add("material", "Which material or surface would you prefer for this item?", MATERIALS);
      if (!dress) keep(); break;
    case "Overall combination":
      add("combination", "What would you like to adjust in the combination?", [...(!dress ? ["Change the top"] : []), "Change the bottom / dress", "Change the color balance", "Change the pattern balance", "Make the look simpler / more statement-making"]);
      if (value("combination") === "Change the top") top();
      if (value("combination") === "Change the bottom / dress") bottom();
      if (value("combination") === "Make the look simpler / more statement-making") add("style", "How would you like the combination to feel?", ["Simpler", "More statement-making"]);
      keep(); palette(); pattern(); break;
    case "Not right for the occasion":
      add("occasionAdjustment", "What should change to make it fit the occasion?", ["More formal", "More casual", "More covered", "More relaxed", "No preference"]);
      add("detail", "Would you like to change a specific item or detail?", [...(!dress ? ["Top"] : []), "Bottom / dress", "Color", "Pattern", "No specific item"]);
      if (value("detail") === "Top") top();
      if (value("detail") === "Bottom / dress") bottom();
      if (value("detail") === "Color") palette();
      if (value("detail") === "Pattern") pattern();
      if (!dress) keep(); break;
  }
  return result;
}
