"use client";
import Image from "next/image";
import Link from "next/link";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { Check, Heart, LoaderCircle, RefreshCw, X } from "lucide-react";
import {
  AGE_OPTIONS,
  QUESTIONS,
  type OnboardingQuestion,
} from "@/lib/questions";
import { OUTFITS, recommendOutfit, type Answers } from "@/lib/outfits";
import { useStudio } from "@/lib/studio-context";
import { useAuth } from "@/lib/auth-context";
const QUESTIONS_ALL: OnboardingQuestion[] = [
  {
    id: "satisfaction",
    title: "How satisfied are you with your wardrobe?",
    subtitle: "Help us understand your daily style.",
    options: [
      { id: "inspired", label: "Very satisfied, looking for new ideas" },
      { id: "refresh", label: "Satisfied, but could be better" },
      { id: "restart", label: "Not satisfied, ready for a fresh start" },
    ],
  },
  ...QUESTIONS,
  {
    id: "priority",
    title: "What matters most in an outfit?",
    subtitle: "One last detail before we put a look together.",
    options: [
      { id: "comfort", label: "Feeling comfortable all day" },
      { id: "versatile", label: "Pieces I can wear in different ways" },
      { id: "expression", label: "Showing a little personality" },
    ],
  },
];
const REFINEMENTS: OnboardingQuestion[] = [
  {
    ...QUESTIONS[0],
    title: "What kind of outfit are you looking for?",
    subtitle: "Let’s take your next look in a new direction.",
  },
  {
    ...QUESTIONS[2],
    title: "Let’s find your colours.",
    subtitle: "Choose a palette for your next suggestion.",
  },
  {
    ...QUESTIONS[3],
    title: "How should this look feel?",
    subtitle: "A small adjustment can make all the difference.",
  },
];
type Stage = "age" | "questions" | "result" | "refine" | "confirmed" | "name";
interface Draft {
  stage: Stage;
  step: number;
  answers: Answers;
  rejected: string[];
  outfitId: string;
  name: string;
}
const INITIAL: Draft = {
  stage: "age",
  step: 0,
  answers: {},
  rejected: [],
  outfitId: "",
  name: "",
};
function validDraft(value: unknown): value is Draft {
  if (!value || typeof value !== "object") return false;
  const d = value as Draft;
  return (
    ["age", "questions", "result", "refine", "confirmed", "name"].includes(
      d.stage,
    ) &&
    Number.isInteger(d.step) &&
    d.step >= 0 &&
    d.step <
      (d.stage === "refine" ? REFINEMENTS.length : QUESTIONS_ALL.length) &&
    !!d.answers &&
    typeof d.answers === "object" &&
    Object.values(d.answers).every(
      (answer) =>
        Array.isArray(answer) && answer.every((v) => typeof v === "string"),
    ) &&
    Array.isArray(d.rejected) &&
    d.rejected.every((id) => typeof id === "string") &&
    typeof d.name === "string" &&
    (d.outfitId === ""
      ? ["age", "questions"].includes(d.stage)
      : OUTFITS.some((o) => o.id === d.outfitId))
  );
}
export default function OutfitBuilder() {
  const { user } = useAuth();
  const { save, ready, error: storageError } = useStudio();
  const key = `style-draft:v1:${user?.email}`;
  const [draft, setDraft] = useState<Draft>(INITIAL);
  const [hydrated, setHydrated] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [draftWarning, setDraftWarning] = useState("");
  const heading = useRef<HTMLHeadingElement>(null);
  const timer = useRef<ReturnType<typeof setTimeout>>();
  const router = useRouter();
  useEffect(() => {
    try {
      const raw = sessionStorage.getItem(key);
      if (raw) {
        const value: unknown = JSON.parse(raw);
        if (validDraft(value)) setDraft(value);
      }
    } catch {
      setDraftWarning(
        "Draft saving is unavailable. Keep this page open to preserve your answers.",
      );
    }
    setHydrated(true);
    return () => {
      clearTimeout(timer.current);
    };
  }, [key]);
  useEffect(() => {
    if (!hydrated) return;
    try {
      sessionStorage.setItem(key, JSON.stringify(draft));
    } catch {
      setDraftWarning(
        "Draft saving is unavailable. Keep this page open to preserve your answers.",
      );
    }
  }, [draft, hydrated, key]);
  useEffect(() => {
    if (hydrated) heading.current?.focus();
  }, [draft.stage, draft.step, hydrated]);
  const { stage, step, answers } = draft;
  const question = stage === "refine" ? REFINEMENTS[step] : QUESTIONS_ALL[step];
  const outfit = OUTFITS.find((item) => item.id === draft.outfitId);
  const progress =
    stage === "age"
      ? 0
      : stage === "questions"
        ? ((step + 1) / (QUESTIONS_ALL.length + 1)) * 100
        : 100;
  function select(questionId: string, option: string, multi = false) {
    setError("");
    setDraft((previous) => {
      const current = previous.answers[questionId] ?? [];
      return {
        ...previous,
        answers: {
          ...previous.answers,
          [questionId]: multi
            ? current.includes(option)
              ? current.filter((v) => v !== option)
              : [...current, option]
            : [option],
        },
      };
    });
  }
  function generate() {
    if (busy) return;
    setBusy(true);
    setError("");
    timer.current = setTimeout(() => {
      const result = recommendOutfit(draft.answers, draft.rejected);
      setDraft((d) => ({
        ...d,
        stage: "result",
        step: 0,
        outfitId: result.id,
      }));
      setBusy(false);
    }, 500);
  }
  function next(event: FormEvent) {
    event.preventDefault();
    if (stage === "age") {
      if (!answers.age?.length) {
        setError("Choose your age range to continue.");
        return;
      }
      setDraft((d) => ({ ...d, stage: "questions", step: 0 }));
      return;
    }
    if (!answers[question.id]?.length) {
      setError("Choose an option to continue.");
      return;
    }
    const last =
      stage === "refine" ? REFINEMENTS.length - 1 : QUESTIONS_ALL.length - 1;
    if (step === last) generate();
    else setDraft((d) => ({ ...d, step: d.step + 1 }));
  }
  function back() {
    setError("");
    setDraft((d) => ({
      ...d,
      stage: d.step ? d.stage : d.stage === "refine" ? "result" : "age",
      step: Math.max(0, d.step - 1),
    }));
  }
  function saveOutfit(event: FormEvent) {
    event.preventDefault();
    if (busy || !outfit) return;
    setError("");
    try {
      save(outfit.id, draft.name);
      setBusy(true);
      try {
        sessionStorage.removeItem(key);
      } catch {
        /* Saved wardrobe remains available. */
      }
      router.push("/wardrobe");
    } catch (e) {
      setError((e as Error).message);
    }
  }
  if (!hydrated)
    return (
      <main id="main-content" className="loading-view" role="status">
        <LoaderCircle className="spin" />
        Opening your styling session…
      </main>
    );
  return (
    <main id="main-content" className="builder">
      <div className="builder-top container">
        <Link href="/dashboard" className="text-link">
          Back to your studio
        </Link>
        <span>
          {stage === "age"
            ? "LET’S GET TO KNOW YOU"
            : stage === "refine"
              ? "A LITTLE FINE-TUNING"
              : "YOUR PERSONAL STYLE EDIT"}
        </span>
      </div>
      <div
        className="progress-track"
        role="progressbar"
        aria-label="Style profile progress"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(progress)}
      >
        <div style={{ width: `${progress}%` }} />
      </div>
      <div
        className={`builder-content ${stage === "age" ? "age-content" : ""}`}
      >
        {draftWarning && (
          <p role="status" className="field-help">
            {draftWarning}
          </p>
        )}
        {stage === "age" ? (
          <>
            <p className="eyebrow">GOOD STYLE STARTS WITH YOU</p>
            <h1 ref={heading} tabIndex={-1}>
              Capsule wardrobe plan
            </h1>
            <p className="muted">
              Let’s find a look to make the everyday feel a little more you.
            </p>
            <Image
              className="age-illustration"
              src="/images/clothes.png"
              alt="Illustrated collection of mix-and-match clothing"
              width={230}
              height={330}
              priority
            />
            <form onSubmit={next}>
              <fieldset>
                <legend>Select your age range</legend>
                <div className="age-options">
                  {AGE_OPTIONS.map((option) => (
                    <label
                      key={option.id}
                      className={`choice age-choice ${answers.age?.includes(option.id) ? "selected" : ""}`}
                    >
                      <input
                        type="radio"
                        name="age"
                        value={option.id}
                        checked={answers.age?.includes(option.id) ?? false}
                        onChange={() => select("age", option.id)}
                        required
                      />
                      <span>{option.label}</span>
                      {answers.age?.includes(option.id) && <Check size={16} />}
                    </label>
                  ))}
                </div>
              </fieldset>
              <button className="button" type="submit">
                Continue
              </button>
            </form>
          </>
        ) : stage === "questions" || stage === "refine" ? (
          <>
            <p className="eyebrow">
              {stage === "refine" ? "REFINEMENT" : "QUESTION"} {step + 1} OF{" "}
              {stage === "refine" ? REFINEMENTS.length : QUESTIONS_ALL.length}
            </p>
            <h1 ref={heading} tabIndex={-1}>
              {question.title}
            </h1>
            <p className="muted">
              {question.subtitle ??
                "Choose the option that feels right for you."}
            </p>
            <form onSubmit={next}>
              <fieldset className="question-options">
                <legend className="sr-only">
                  {question.title}
                  {question.multi ? " Choose one or more." : ""}
                </legend>
                {question.options.map((option) => (
                  <label
                    key={option.id}
                    className={`choice ${answers[question.id]?.includes(option.id) ? "selected" : ""}`}
                  >
                    <input
                      type={question.multi ? "checkbox" : "radio"}
                      name={question.id}
                      value={option.id}
                      checked={
                        answers[question.id]?.includes(option.id) ?? false
                      }
                      onChange={() =>
                        select(question.id, option.id, question.multi)
                      }
                    />
                    <span>{option.label}</span>
                    <span className="choice-indicator" aria-hidden="true">
                      {answers[question.id]?.includes(option.id) && (
                        <Check size={14} />
                      )}
                    </span>
                  </label>
                ))}
              </fieldset>
              {question.multi && (
                <p className="field-help">Choose as many as you like.</p>
              )}
              <div className="builder-actions">
                <button
                  type="button"
                  className="button button-secondary"
                  disabled={busy}
                  onClick={back}
                >
                  Back
                </button>
                <button type="submit" className="button" disabled={busy}>
                  {busy ? (
                    <>
                      <LoaderCircle size={17} className="spin" />
                      Finding your look…
                    </>
                  ) : (
                    "Continue"
                  )}
                </button>
              </div>
            </form>
          </>
        ) : outfit ? (
          <>
            <p className="eyebrow">
              {stage === "result"
                ? "A LOOK, JUST FOR YOU"
                : stage === "confirmed"
                  ? "LOOKS LIKE A MATCH"
                  : "MAKE IT YOURS"}
            </p>
            <h1 ref={heading} tabIndex={-1}>
              {stage === "result"
                ? "Would you wear something like this?"
                : stage === "confirmed"
                  ? "Here is your outfit."
                  : "Name your outfit."}
            </h1>
            <p className="muted">
              {stage === "result"
                ? "Love it, or let’s keep looking. Your style has the final say."
                : stage === "confirmed"
                  ? "Good pieces. Your personality. A look that feels right."
                  : "Give your new favourite a name to remember."}
            </p>
            <div className="result-image">
              <Image
                src={outfit.image}
                alt={outfit.description}
                fill
                sizes="300px"
                priority
              />
            </div>
            {stage === "result" && (
              <>
                <p className="result-title">{outfit.title}</p>
                <div className="builder-actions">
                  <button
                    className="button button-secondary"
                    onClick={() =>
                      setDraft((d) => ({
                        ...d,
                        stage: "refine",
                        step: 0,
                        rejected: [...d.rejected, d.outfitId],
                      }))
                    }
                  >
                    <X size={17} />
                    Not quite
                  </button>
                  <button
                    className="button"
                    onClick={() =>
                      setDraft((d) => ({ ...d, stage: "confirmed" }))
                    }
                  >
                    <Heart size={17} />
                    Love this look
                  </button>
                </div>
                <button
                  className="subtle-button"
                  onClick={() =>
                    setDraft((d) => ({ ...d, stage: "questions", step: 0 }))
                  }
                >
                  Edit my answers
                </button>
              </>
            )}
            {stage === "confirmed" && (
              <button
                className="button"
                onClick={() => setDraft((d) => ({ ...d, stage: "name" }))}
              >
                <Check size={18} />
                OK, let’s save it
              </button>
            )}
            {stage === "name" && (
              <form className="name-form" onSubmit={saveOutfit}>
                <div className="field">
                  <label htmlFor="outfit-name">Outfit name</label>
                  <input
                    id="outfit-name"
                    name="outfitName"
                    placeholder="e.g. My Sunday kind of outfit"
                    value={draft.name}
                    required
                    maxLength={80}
                    onChange={(e) =>
                      setDraft((d) => ({ ...d, name: e.target.value }))
                    }
                    aria-describedby="name-help"
                  />
                  <p id="name-help" className="field-help">
                    A name you’ll recognise in your wardrobe.
                  </p>
                </div>
                <button
                  className="button full-width"
                  disabled={busy || !ready}
                  type="submit"
                >
                  {busy ? "Saving…" : "Save outfit"}
                </button>
                <button
                  className="subtle-button"
                  type="button"
                  disabled={busy}
                  onClick={() =>
                    setDraft((d) => ({ ...d, stage: "confirmed" }))
                  }
                >
                  Back
                </button>
              </form>
            )}
          </>
        ) : (
          <div className="empty-state">
            <h1 ref={heading} tabIndex={-1}>
              Let’s start fresh.
            </h1>
            <button className="button" onClick={() => setDraft(INITIAL)}>
              <RefreshCw size={17} />
              Start styling
            </button>
          </div>
        )}
        {(error || storageError) && (
          <p className="error-message" role="alert">
            {error || storageError}
          </p>
        )}
        <p className="local-note">
          Sample styling experience · Curated from the supplied outfit
          collection.
        </p>
      </div>
    </main>
  );
}
