"""Builds src/main/resources/db/demo.sql: a few hundred made-up models with a believable history.

    python scripts/generate_demo.py

The data is invented (names, owners, numbers); nothing is taken from a real company. It exists so the
list has enough rows to page through, the review queue has a backlog and the Overview has something
to draw. The same seed gives the same file every time.

The file is one idempotent statement: a model whose business key (DEMO-0001 ...) is already there is
left alone and gets no second history. It is loaded only by the dev profile (application-dev.yaml).
Ages are hours before the first load, so the last two weeks are never empty on a fresh database.
"""
import math
import random
from pathlib import Path

COUNT = 260
SEED = 2026
OUT = Path(__file__).resolve().parent.parent / "src" / "main" / "resources" / "db" / "demo.sql"

# the same limits the application enforces for PRODUCTION (application.yaml: app.policy)
MIN_ACCURACY, MIN_F1, MAX_LATENCY = 0.80, 0.70, 500

OWNERS = [("demo.user", 36), ("admin", 8), ("ana.sarsen", 10), ("bekzat.m", 10), ("dana.k", 9),
          ("erlan.t", 8), ("gulnara.a", 8), ("ilyas.b", 6), ("madina.s", 5)]

BOOST = ("Gradient boosting", "XGBoost"), ("Gradient boosting", "LightGBM"), ("Gradient boosting", "CatBoost")
FOREST = ("Random forest", "scikit-learn"),
LINEAR = ("Logistic regression", "scikit-learn"), ("Linear regression", "scikit-learn")
NET = ("Neural network", "PyTorch"), ("Neural network", "TensorFlow"), ("Neural network", "Keras")
CNN = ("Convolutional network", "PyTorch"), ("Convolutional network", "TensorFlow"), ("Convolutional network", "ONNX")
LANG = ("Transformer", "transformers"), ("Fine-tuned transformer", "PyTorch")
SEQ = ("LSTM", "Keras"), ("LSTM", "PyTorch"), ("Prophet", "Prophet")
CLUSTER = ("K-means", "scikit-learn"), ("Isolation forest", "scikit-learn")
FACTOR = ("Matrix factorization", "TensorFlow"), ("Neural network", "PyTorch")

BASES = [
    ("Churn predictor", "Predicts which customers leave in the next 30 days.", BOOST + LINEAR),
    ("Fraud detector", "Flags suspicious card payments before they are settled.", BOOST + FOREST),
    ("Price optimizer", "Suggests a price that keeps the margin and the conversion.", BOOST),
    ("Demand forecast", "Weekly demand per store and product group.", SEQ),
    ("Recommender", "Shows the next products a visitor may like.", FACTOR + NET),
    ("Ticket classifier", "Routes support tickets to the right team.", LANG),
    ("Image tagger", "Adds tags to product photos.", CNN),
    ("Credit scoring", "Scores loan applications from the applicant's history.", BOOST + LINEAR),
    ("Lead scorer", "Ranks new leads by the chance they become customers.", BOOST + FOREST),
    ("Sentiment analyzer", "Marks reviews as positive, neutral or negative.", LANG),
    ("Spam filter", "Stops unwanted messages in the contact form.", LINEAR + FOREST),
    ("ETA estimator", "Estimates the delivery time of an order.", BOOST + NET),
    ("Anomaly detector", "Finds unusual spikes in service metrics.", CLUSTER),
    ("Customer segmentation", "Groups customers by how they buy.", CLUSTER),
    ("Basket analysis", "Finds products that are bought together.", FACTOR),
    ("Document OCR", "Reads text from scanned documents.", CNN + LANG),
    ("Invoice parser", "Extracts the totals and dates from invoices.", LANG),
    ("Speech to text", "Turns call recordings into text.", LANG + NET),
    ("Voice intent", "Understands what a caller wants.", LANG),
    ("Chatbot intent", "Picks the intent of a chat message.", LANG),
    ("Search ranking", "Orders search results by how useful they are.", BOOST + NET),
    ("Query rewrite", "Fixes typos and expands short search queries.", LANG),
    ("Ad click model", "Predicts the chance that a banner is clicked.", BOOST + NET),
    ("Inventory planner", "Suggests how much stock to order.", SEQ + BOOST),
    ("Route optimizer", "Plans the order of stops for a courier.", NET + BOOST),
    ("Energy forecast", "Forecasts the power use of a building.", SEQ),
    ("Equipment failure", "Predicts which machine fails in the next week.", BOOST + FOREST),
    ("Quality inspection", "Spots defects on the production line from camera images.", CNN),
    ("Face blur", "Blurs faces in street photos.", CNN),
    ("Sign detector", "Finds road signs in dash camera video.", CNN),
    ("Language detector", "Detects the language of a text.", LINEAR + LANG),
    ("Toxicity filter", "Hides abusive comments.", LANG),
    ("Resume matcher", "Matches resumes with open positions.", LANG + FACTOR),
    ("Loan default", "Predicts which loans will not be repaid.", BOOST + LINEAR),
    ("Insurance claims", "Estimates the cost of a new claim.", BOOST + LINEAR),
    ("Medical triage", "Sorts incoming cases by urgency.", BOOST + NET),
    ("Delivery delay", "Warns when an order will be late.", BOOST),
    ("Warehouse picking", "Orders the picking list to shorten the walk.", NET),
    ("Review summarizer", "Writes a two-line summary of many reviews.", LANG),
    ("Title generator", "Suggests titles for product pages.", LANG),
    ("Entity extractor", "Finds names, places and amounts in free text.", LANG),
    ("Address parser", "Splits a typed address into its parts.", LANG + LINEAR),
    ("Duplicate finder", "Finds records that describe the same customer.", FOREST + BOOST),
    ("Seat planner", "Predicts how full a vehicle will be.", SEQ + BOOST),
]

VERSIONS = ["1.0.0", "1.1.0", "1.2.0", "2.0.0", "2.1.0", "3.0.0"]
STATUSES = [("DRAFT", 22), ("EVALUATED", 18), ("PRODUCTION", 38), ("REJECTED", 22)]


def pick(rng, weighted):
    return rng.choices([w[0] for w in weighted], weights=[w[1] for w in weighted])[0]


def sql(value):
    if value is None:
        return "NULL"
    if isinstance(value, (int, float)):
        return repr(round(value, 4)) if isinstance(value, float) else str(value)
    return "'" + str(value).replace("'", "''") + "'"


def f1_of(p, r):
    return 2 * p * r / (p + r)


def measure(rng, good):
    """precision, recall, f1, latency. 'good' keeps every value inside the production limits."""
    while True:
        p = rng.uniform(0.62, 0.97)
        r = rng.uniform(0.55, 0.97)
        latency = min(900.0, math.exp(rng.gauss(4.0, 0.9)))
        f1 = f1_of(p, r)
        if not good or (f1 >= MIN_F1 + 0.01 and latency <= MAX_LATENCY - 20):
            return round(p, 3), round(r, 3), round(f1, 3), round(latency, 1)


def rejection(rng):
    """metrics and the reason that go together, so the history reads as a real decision."""
    kind = rng.choice(["recall", "f1", "latency", "accuracy", "drift"])
    p, r, f1, latency = measure(rng, True)
    if kind == "recall":
        r = round(rng.uniform(0.28, 0.5), 3)
        f1 = round(f1_of(p, r), 3)
        return (p, r, f1, latency), f"Recall is {r * 100:.0f}%: it misses too many real cases"
    if kind == "f1":
        p, r = round(rng.uniform(0.52, 0.68), 3), round(rng.uniform(0.5, 0.66), 3)
        f1 = round(f1_of(p, r), 3)
        return (p, r, f1, latency), f"F1 is {f1 * 100:.0f}%, below the 70% a model needs"
    if kind == "latency":
        latency = round(rng.uniform(620, 1400), 1)
        return (p, r, f1, latency), f"Too slow: {latency:.0f} ms per prediction, the limit is 500 ms"
    if kind == "accuracy":
        return (p, r, f1, latency), "Accuracy on the new data is below 80%"
    return (p, r, f1, latency), "Results changed a lot between two test sets, retrain and register again"


def build(rng):
    # every name gets 1-6 versions; once all base names are used, more are made by adding a market
    plan = []
    for qualifier in ["", " (retail)", " (B2B)", " (mobile)", " (EU)", " (Kazakhstan)", " (pilot)"]:
        bases = BASES if not qualifier else rng.sample(BASES, len(BASES) // 2)
        for name, description, combos in bases:
            versions = rng.choices([1, 2, 3, 4, 5, 6], weights=[10, 14, 18, 20, 18, 20])[0]
            for v in range(versions):
                plan.append((name + qualifier, description, combos, VERSIONS[v], v))
        if len(plan) >= COUNT:
            break
    plan = plan[:COUNT]

    # a newer version is always younger than the one before it
    groups = {}
    for i, (name, *_rest) in enumerate(plan):
        groups.setdefault(name, []).append(i)
    ages = {}
    for indexes in groups.values():
        drawn = sorted((int(min(2100, rng.expovariate(1 / 420.0) + 6)) for _ in indexes), reverse=True)
        for i, age in zip(indexes, drawn):
            ages[i] = age

    models, events = [], []
    for index, (name, description, combos, version, v) in enumerate(plan, start=1):
        key = f"DEMO-{index:04d}"
        algorithm, framework = rng.choice(combos)
        owner = pick(rng, OWNERS)
        status = pick(rng, STATUSES)
        text = "" if rng.random() < 0.08 else description
        if rng.random() < 0.06:
            algorithm = None

        age = ages[index - 1]
        # a young model has its steps close together, but none of them happens "now"
        evaluated_age = age - rng.randint(1, max(1, min(60, age * 2 // 3)))
        decided_age = evaluated_age - rng.randint(1, max(1, min(96, evaluated_age * 2 // 3)))

        accuracy = note = None
        metrics = (None, None, None, None)
        if status == "DRAFT":
            if rng.random() < 0.35:
                metrics = measure(rng, False)
        elif status == "EVALUATED":
            metrics = measure(rng, rng.random() < 0.75)
        elif status == "PRODUCTION":
            metrics = measure(rng, True)
            accuracy = round(rng.uniform(MIN_ACCURACY + 0.01, 0.975), 4)
        else:
            metrics, note = rejection(rng)

        last_age = {"DRAFT": age, "EVALUATED": evaluated_age}.get(status, decided_age)
        models.append((key, name, version, algorithm, framework, text, owner, status, accuracy, *metrics, note,
                       age, last_age))

        events.append((key, "REGISTERED", None, "DRAFT", owner, None, None, age))
        if status != "DRAFT":
            events.append((key, "EVALUATED", "DRAFT", "EVALUATED", owner, None, None, evaluated_age))
        if status == "PRODUCTION":
            events.append((key, "PROMOTED", "EVALUATED", "PRODUCTION", "admin", accuracy, None, decided_age))
        if status == "REJECTED":
            events.append((key, "REJECTED", "EVALUATED", "REJECTED", "admin", None, note, decided_age))
    return models, events


def main():
    rng = random.Random(SEED)
    models, events = build(rng)

    model_rows = ",\n  ".join("(" + ", ".join(sql(v) for v in m) + ")" for m in models)
    event_rows = ",\n  ".join("(" + ", ".join(sql(v) for v in e) + ")" for e in events)

    OUT.write_text(
        "-- Invented models for the dev profile, so there is something to page through.\n"
        "-- Generated by scripts/generate_demo.py, do not edit by hand. Safe to run again: a model whose key\n"
        "-- is already there is left alone and gets no second history.\n"
        "WITH demo (business_key, name, model_version, algorithm, framework, description, owner, status, accuracy,\n"
        "           precision_score, recall_score, f1_score, latency_ms, decision_note, created_hours, updated_hours) AS (\n"
        f"VALUES\n  {model_rows}\n"
        "),\n"
        "inserted AS (\n"
        "  INSERT INTO ml_model (id, business_key, status, name, description, algorithm, framework, model_version, owner,\n"
        "                        accuracy, precision_score, recall_score, f1_score, latency_ms, decision_note,\n"
        "                        created_at, updated_at)\n"
        "  SELECT md5('demo:' || d.business_key)::uuid, d.business_key, d.status, d.name, d.description,\n"
        "         d.algorithm, d.framework, d.model_version, d.owner,\n"
        "         d.accuracy::double precision, d.precision_score::double precision, d.recall_score::double precision,\n"
        "         d.f1_score::double precision, d.latency_ms::double precision, d.decision_note,\n"
        "         now() - make_interval(hours => d.created_hours::int), now() - make_interval(hours => d.updated_hours::int)\n"
        "  FROM demo d\n"
        "  ON CONFLICT (business_key) DO NOTHING\n"
        "  RETURNING id, business_key\n"
        ")\n"
        "INSERT INTO model_event (model_id, event_type, from_status, to_status, actor, accuracy, note, created_at)\n"
        "SELECT i.id, e.event_type, e.from_status, e.to_status, e.actor, e.accuracy::double precision, e.note,\n"
        "       now() - make_interval(hours => e.age_hours::int)\n"
        "FROM inserted i\n"
        "JOIN (VALUES\n"
        f"  {event_rows}\n"
        ") AS e (business_key, event_type, from_status, to_status, actor, accuracy, note, age_hours)\n"
        "  ON e.business_key = i.business_key;\n",
        encoding="utf-8", newline="\n")

    by_status = {}
    for m in models:
        by_status[m[7]] = by_status.get(m[7], 0) + 1
    print(f"wrote {len(models)} models and {len(events)} steps to {OUT}")
    print(by_status)


if __name__ == "__main__":
    main()
