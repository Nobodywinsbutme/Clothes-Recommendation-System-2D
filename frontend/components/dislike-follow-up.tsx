"use client";
import Image from "next/image";
import { useEffect, useRef, useState } from "react";
import { Check } from "lucide-react";
import { dislikeQuestions, type FeedbackAnswers } from "@/lib/questions";
import type { Outfit } from "@/lib/outfits";

export interface ConfirmedFeedback { outfitId: string; answers: FeedbackAnswers; persistence: "session"; confirmedAt: string }
export default function DislikeFollowUp({ outfit, onCancel, onApply }: {
  outfit: Outfit; onCancel: () => void; onApply: (feedback: ConfirmedFeedback) => void;
}) {
  const [answers, setAnswers] = useState<FeedbackAnswers>({});
  const [step, setStep] = useState(0);
  const [error, setError] = useState("");
  const [applied, setApplied] = useState(false);
  const submitted = useRef(false);
  const heading = useRef<HTMLHeadingElement>(null);
  // Current reference collection contains separate tops and bottoms only.
  const questions = dislikeQuestions(answers, "separates");
  const current = questions[step];
  useEffect(() => { heading.current?.focus(); }, [step]);
  const change = (option: string) => {
    // A changed upstream answer invalidates every dependent answer.
    const retained = Object.fromEntries(questions.slice(0, step).flatMap(q => answers[q.id] ? [[q.id, answers[q.id]]] : []));
    setAnswers({ ...retained, [current.id]: [option] });
    setError("");
  };
  return <section aria-label="Outfit feedback">
    <p className="eyebrow">{applied ? "CHANGE REQUEST SAVED" : current ? `REFINE YOUR LOOK · ${step + 1}` : "REVIEW YOUR CHANGE"}</p>
    <h1 ref={heading} tabIndex={-1}>{applied ? "Your current outfit is still here." : current?.title ?? "Do you want to apply the change and see a new suggestion?"}</h1>
    <div className="feedback-context">
      <Image src={outfit.image} alt={outfit.description} width={110} height={140} />
      <div><strong>{outfit.title}</strong><p className="field-help">Use this look as your reference.</p></div>
    </div>
    {applied ? <>
      <p role="status">Your change request is saved for this session. Garment replacements are not available in this reference collection yet, so we’ve kept your current outfit.</p>
      <p className="field-help">No alternative can currently be verified against your requested details, items to keep, and avoids. Edit your preferences or return to this look.</p>
      <button className="button" onClick={onCancel}>Return to current outfit</button>
    </> : current ? <form onSubmit={event => {
      event.preventDefault();
      if (!answers[current.id]?.length) { setError("Choose an option to continue."); return; }
      const scope = answers.scope?.[0] ?? (answers.reason?.[0] === "Top style" || answers.combination?.[0] === "Change the top" || answers.detail?.[0] === "Top" ? "Top" : answers.reason?.[0] === "Bottom / dress style" || answers.combination?.[0] === "Change the bottom / dress" || answers.detail?.[0] === "Bottom / dress" ? "Bottom" : undefined); const keep = answers.keep?.[0];
      if (current.id === "keep" && ((scope === "Top" && keep === "Keep the top") || (scope === "Bottom" && keep === "Keep the trousers / skirt"))) {
        setError("Choose the other item or keep no item: the item you are changing cannot also be kept unchanged."); return;
      }
      setError(""); setStep(s => s + 1);
    }}>
      <fieldset className="question-options"><legend className="sr-only">{current.title}</legend>
        {current.options.map(option => <label key={option.id} className={`choice ${answers[current.id]?.includes(option.id) ? "selected" : ""}`}>
          <input type="radio" name={current.id} checked={answers[current.id]?.includes(option.id) ?? false} onChange={() => change(option.id)} />
          <span>{option.label}</span><span className="choice-indicator" aria-hidden="true">{answers[current.id]?.includes(option.id) && <Check size={14} />}</span>
        </label>)}
      </fieldset>
      <div className="builder-actions"><button type="button" className="button button-secondary" onClick={() => { setError(""); step ? setStep(s => s - 1) : onCancel(); }}>Back</button><button type="submit" className="button">Continue</button></div>
    </form> : <>
      <dl className="feedback-summary">{questions.map(q => <div key={q.id}><dt>{q.title}</dt><dd>{answers[q.id]?.join(", ")}</dd></div>)}</dl>
      <p className="field-help">The catalog replacement service is not connected. Applying saves your request for this session; it will keep this outfit until a matching replacement is available. No long-term preference is saved.</p>
      <div className="builder-actions"><button className="button button-secondary" onClick={onCancel}>Cancel and keep current outfit</button><button className="button" disabled={applied} onClick={() => {
        if (submitted.current) return;
        submitted.current = true;
        onApply({ outfitId: outfit.id, answers, persistence: "session", confirmedAt: new Date().toISOString() });
        setApplied(true);
      }}>Apply change</button></div>
      <button className="subtle-button" onClick={() => setStep(questions.length - 1)}>Back to answers</button>
    </>}
    {!applied && <button className="subtle-button" onClick={onCancel}>Keep current outfit</button>}
    {error && <p className="error-message" role="alert">{error}</p>}
  </section>;
}
