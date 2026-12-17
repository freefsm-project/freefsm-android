# Throwaway commercial forms and action reviews

[Commercial decision](https://github.com/freefsm-project/freefsm-android/issues/11) · [Original navigation study](https://github.com/freefsm-project/freefsm-android/tree/8c868dfee2822f17fd8d19db97265dc8cb88326a/.scratch/android-full-field-api/prototypes/phone-navigation)

Where should someone check an action's effects before committing? The reviewed choice is **B — Focused**: one dedicated screen with a specific persistent action. The underlying navigation stays on the previously selected four destinations. A (inline) and C (guided) compare review layouts only.

From the repository root run:

```sh
python3 -m http.server 8765 --bind 127.0.0.1 --directory .scratch/android-full-field-api/prototypes/phone-navigation
```

Open **http://127.0.0.1:8765/?variant=B**. Use the floating arrows to compare during review. Reload or change scenario to reset fictional in-memory data. Stop the server with Ctrl+C.

- Try a partial Payment. Leave the method blank, then select it and retry.
- Return to the Invoice via **← Document**. Edit a line, adjustments and Custom Fields; save locally. Reset between independent examples.
- Request Delivery of a stale PDF, review recipients and the visible message, or inspect a retry of a failed Delivery.
- Go to Billing, open the Estimate, convert and enter the missing purchase order. Use **Simulate server confirmation of conversion** while viewing the Estimate or after navigating to Time. Compare automatic opening with the **Open Invoice** notice.
- Review reversion on the original Invoice. Try the settlement lock, view-only, offline, tax-exempt and commercial conflict scenarios. In conflict review choose Server for title and Mine for terms.

This browser sketch illustrates decisions, not Android implementation or conformance evidence. No real account, server effects, mail, payments or storage. Prices, rounding, field definitions, transitions, attachments, retry history and confirmation are illustrative. The queue deliberately leaves most actions pending. Use the canonical PRD and published schemas for rules and the issue resolution for reviewed behavior.
