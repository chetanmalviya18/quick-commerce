#!/usr/bin/env bash
# Sends a signed fake Razorpay webhook to the local gateway.
# Usage: scripts/simulate-razorpay-webhook.sh <razorpay_order_id> <amount_paise> [captured|failed]
# Optional: WEBHOOK_URL=...  EVENT_ID_OVERRIDE=evt_fixed_1
set -euo pipefail

ORDER_ID="${1:?razorpay order id}"
AMOUNT="${2:?amount in paise}"
KIND="${3:-captured}"
SECRET="${RAZORPAY_WEBHOOK_SECRET:?set RAZORPAY_WEBHOOK_SECRET first}"
URL="${WEBHOOK_URL:-http://localhost:8080/api/v1/payments/webhook/razorpay}"
EVENT_ID="${EVENT_ID_OVERRIDE:-evt_sim_$(date +%s%N)}"
PAYMENT_ID="pay_sim_$(date +%s)"

PAYLOAD=$(printf '{"entity":"event","event":"payment.%s","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":%s,"currency":"INR","status":"%s","error_description":"Simulated failure"}}}}' "$KIND" "$PAYMENT_ID" "$ORDER_ID" "$AMOUNT" "$KIND")
SIGNATURE=$(printf '%s' "$PAYLOAD" | openssl dgst -sha256 -hmac "$SECRET" | sed 's/^.* //')

curl -i -X POST "$URL" -H "Content-Type: application/json" -H "X-Razorpay-Signature: $SIGNATURE" -H "X-Razorpay-Event-Id: $EVENT_ID" --data-binary "$PAYLOAD"
echo