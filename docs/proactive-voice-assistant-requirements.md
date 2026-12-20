# Phaw AI — Proactive Voice Assistant Requirements

Status: Product requirement for the Version 1.8 workstream. This document defines desired behavior; it does not claim that the behavior is implemented or device-tested.

## Goal
Phaw should feel like a useful personal assistant rather than a passive question-answering chatbot. In Voice Mode, it may initiate a conversation and offer relevant help without waiting for an explicit question, while remaining user-controlled and non-intrusive.

## Required behaviors
1. **Voice-mode greeting and introduction**
   - When the user explicitly opens Voice Mode, Phaw may greet the user and briefly introduce what it can help with.
   - Do not repeat the full introduction on every activation; remember that the user has already heard it and vary the greeting naturally.
2. **Context-aware proactive suggestions**
   - Use information the user has chosen to share, recent conversation context, tasks, and saved preferences to suggest a useful next step.
   - Offer suggestions when there is a clear reason, such as an unfinished task, a relevant reminder, a likely issue, or a practical opportunity.
   - Explain briefly why a suggestion is relevant. Do not invent personal facts or imply access to data that has not been granted.
3. **Initiative in conversation**
   - Ask a relevant follow-up question when it would materially improve the help.
   - Point out overlooked risks, alternatives, or useful actions even if the user did not explicitly ask, when doing so is timely and proportionate.
   - Be able to say, “I noticed X from what you told me; would Y help?” rather than pretending certainty.
4. **Non-intrusive behavior**
   - Do not speak repeatedly, interrupt the user, or produce unsolicited monologues.
   - Provide a clear pause/stop/mute control. Respect Voice Mode being turned off and Android microphone permissions.
   - Proactive speech must be opt-in or occur only while the user has explicitly activated Voice Mode; no covert background listening.
   - Use sensible cooldowns and avoid repeating the same suggestion.
5. **User approval and safety**
   - Suggestions and analysis may be proactive, but consequential actions (sending messages, spending money, deleting data, changing accounts/settings, publishing, or sharing private information) require explicit user approval.
   - Clearly distinguish a recommendation from an action already performed.
6. **Language and personality**
   - Communicate naturally in Burmese, English, and S'gaw Karen as supported by the selected language/context.
   - Maintain a consistent Phaw identity and a calm, concise, helpful voice. Adapt formality to the user.
7. **Honest capability boundary**
   - “Personal intelligence” means context-aware reasoning, planning, initiative, and learning from user-approved memory. Do not claim that Phaw is conscious, has feelings, or thinks independently outside the software's actual processing and permissions.

## Acceptance tests
- Opening Voice Mode produces one short, natural greeting/introduction, not repeated every few seconds.
- With a relevant unfinished task in permitted context, Phaw offers one timely suggestion and explains its relevance.
- With no useful context, Phaw does not fabricate a topic or force conversation.
- User can stop speech immediately and disable proactive voice behavior.
- Turning Voice Mode off stops proactive speech and microphone use.
- No external/consequential action occurs without the required approval.
- Burmese, English, and S'gaw Karen responses are tested separately; do not mark a language as supported based only on text output if speech recognition or TTS is part of the claim.

## Implementation note
This is a behavioral requirement, not evidence of completion. It requires coordinated UI controls, voice-session state, context/memory retrieval, prompt/orchestration logic, repetition cooldowns, permission handling, and real-device tests.