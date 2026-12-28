import Anthropic from "@anthropic-ai/sdk";
import { zodOutputFormat } from "@anthropic-ai/sdk/helpers/zod";
import { z } from "zod";
import type { SchemaIds } from "./handler";

/** Returned when the output cannot be parsed; the handler treats it as an invalid answer and retries. */
const UNPARSEABLE = { unparseable: true };

export function makeAsk(apiKey: string, model: string) {
  const client = new Anthropic({ apiKey, maxRetries: 0 });

  return async function ask(prompt: string, ids: SchemaIds, timeoutMs: number): Promise<unknown | "refusal"> {
    if (ids.warmupIds.length === 0 || ids.exerciseIds.length === 0) throw new Error("no candidate exercises");
    const schema = z.object({
      days: z.array(
        z.object({
          warmup: z.array(z.enum(ids.warmupIds as [string, ...string[]])),
          exercises: z.array(
            z.object({
              exerciseId: z.enum(ids.exerciseIds as [string, ...string[]]),
              sets: z.number(),
              reps: z.string(),
              restSec: z.number(),
            }),
          ),
        }),
      ),
      coachNote: z.string(),
    });

    try {
      const response = await client.beta.messages.parse({
        model,
        max_tokens: 16000,
        betas: ["server-side-fallback-2026-07-01"],
        fallbacks: "default",
        output_config: { effort: "high", format: zodOutputFormat(schema) },
        messages: [{ role: "user", content: [{ type: "text" as const, text: prompt }] }],
      }, { timeout: timeoutMs });
      if (response.stop_reason === "refusal") return "refusal";
      return response.parsed_output;
    } catch (e) {
      // API, network and auth failures are real errors; anything else is output that did not parse.
      if (e instanceof Anthropic.APIError) throw e;
      console.error("generatePlan: unparseable model output", e instanceof Error ? e.name : "unknown");
      return UNPARSEABLE;
    }
  };
}
