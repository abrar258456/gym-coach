import Anthropic from "@anthropic-ai/sdk";
import { zodOutputFormat } from "@anthropic-ai/sdk/helpers/zod";
import { z } from "zod";
import type { Candidate } from "./candidates";
import { buildPrompt, type Language } from "./prompt";

export function makeAsk(apiKey: string, model: string) {
  const client = new Anthropic({ apiKey });

  return async function ask(
    images: Buffer[],
    language: Language,
    list: Candidate[],
    previousErrors?: string[],
  ): Promise<unknown | "refusal"> {
    const ids = list.map((c) => c.id);
    if (ids.length === 0) throw new Error("no candidate exercises");
    const schema = z.object({
      isGymMachine: z.boolean(),
      name: z.string(),
      exerciseIds: z.array(z.enum(ids as [string, ...string[]])),
      confidence: z.number(),
    });

    let text = buildPrompt(language, list, images.length > 1);
    if (previousErrors && previousErrors.length > 0) {
      text += `\n\nYour previous answer was rejected for these reasons, fix them:\n- ${previousErrors.join("\n- ")}`;
    }

    const response = await client.beta.messages.parse({
      model,
      max_tokens: 2000,
      betas: ["server-side-fallback-2026-07-01"],
      fallbacks: "default",
      output_config: { effort: "medium", format: zodOutputFormat(schema) },
      messages: [
        {
          role: "user",
          content: [
            ...images.map((img) => ({
              type: "image" as const,
              source: { type: "base64" as const, media_type: "image/jpeg" as const, data: img.toString("base64") },
            })),
            { type: "text" as const, text },
          ],
        },
      ],
    });

    if (response.stop_reason === "refusal") return "refusal";
    return response.parsed_output;
  };
}
