/* Onboarding questions for style profiling */

export interface QuestionOption {
  id: string;
  label: string;
  emoji?: string;
}

export interface OnboardingQuestion {
  id: string;
  title: string;
  subtitle?: string;
  options: QuestionOption[];
  multi?: boolean; // allow multi-select
}

export const AGE_OPTIONS: QuestionOption[] = [
  { id: "under18", label: "Under 18", emoji: "🌱" },
  { id: "18-24", label: "18 – 24", emoji: "🌿" },
  { id: "25-34", label: "25 – 34", emoji: "🌳" },
  { id: "35-44", label: "35 – 44", emoji: "🍂" },
  { id: "45+", label: "45+", emoji: "🌟" },
];

export const QUESTIONS: OnboardingQuestion[] = [
  {
    id: "style",
    title: "What style speaks to you?",
    subtitle: "Pick all that resonate with your vibe.",
    multi: true,
    options: [
      { id: "casual", label: "Casual & Relaxed", emoji: "👕" },
      { id: "minimalist", label: "Minimalist", emoji: "🤍" },
      { id: "streetwear", label: "Streetwear", emoji: "🧢" },
      { id: "classic", label: "Classic / Preppy", emoji: "👔" },
      { id: "bohemian", label: "Bohemian", emoji: "🌸" },
      { id: "edgy", label: "Edgy / Alternative", emoji: "🖤" },
    ],
  },
  {
    id: "occasion",
    title: "What's the occasion?",
    subtitle: "Where will you wear this outfit?",
    options: [
      { id: "everyday", label: "Everyday", emoji: "☀️" },
      { id: "work", label: "Work / Office", emoji: "💼" },
      { id: "date", label: "Date Night", emoji: "🌙" },
      { id: "party", label: "Party / Going Out", emoji: "🎉" },
      { id: "outdoor", label: "Outdoor / Active", emoji: "🏕️" },
    ],
  },
  {
    id: "palette",
    title: "Which color palette do you prefer?",
    options: [
      { id: "neutral", label: "Neutrals & Earth tones", emoji: "🤎" },
      { id: "cool", label: "Cool tones (blues, greens)", emoji: "💙" },
      { id: "warm", label: "Warm tones (reds, oranges)", emoji: "🧡" },
      { id: "mono", label: "Monochrome (black & white)", emoji: "🖤" },
      { id: "colorful", label: "Bold & Colorful", emoji: "🌈" },
    ],
  },
  {
    id: "fit",
    title: "How do you like your fit?",
    options: [
      { id: "relaxed", label: "Relaxed / Oversized", emoji: "🛋️" },
      { id: "regular", label: "Regular fit", emoji: "👤" },
      { id: "slim", label: "Slim / Tailored", emoji: "✂️" },
    ],
  },
  {
    id: "season",
    title: "What season are you dressing for?",
    options: [
      { id: "spring", label: "Spring", emoji: "🌷" },
      { id: "summer", label: "Summer", emoji: "🌞" },
      { id: "autumn", label: "Autumn", emoji: "🍁" },
      { id: "winter", label: "Winter", emoji: "❄️" },
    ],
  },
];
