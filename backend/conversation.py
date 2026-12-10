import threading

from android_bridge import request_android
from llama_bridge import ask_llama

SESSIONS = {}
SESSION_LOCK = threading.RLock()

WELCOME = (
    "Welcome to FreshPlate!\n\n"
    "Send a food photograph for recognition "
    "and nutritional assessment.\n\n"
    "You can also ask general food and "
    "nutrition questions.\n\n"
    "Commands: HELP, STATUS, CANCEL, RESET."
)


def new_session():

    return {
        "pending_food": None,
        "awaiting_correction": False,
        "nutrition": None,
    }


def format_nutrition(result):

    serving = result.get("serving_grams")

    serving_text = (
        f"{serving} g (assumed)"
        if serving
        else "Recipe estimate; yield unknown"
    )

    message = (
        "*FreshPlate Nutritional Assessment*\n\n"
        f"Food: {result['food_name'].title()}\n"
        f"Serving: {serving_text}\n\n"
        f"Calories: {result['calories_kcal']:.2f} kcal\n"
        f"Protein: {result['protein_g']:.2f} g\n"
        f"Carbohydrates: "
        f"{result['carbohydrates_g']:.2f} g\n"
        f"Fat: {result['fat_g']:.2f} g\n\n"
        "Source: Offline USDA FoodData Central.\n"
        "Values are approximate. Portion weight "
        "is not measured from the image."
    )

    if result.get("preliminary_recipe"):

        message += (
            "\nThis assessment uses a "
            "preliminary assumed recipe."
        )

    message += (
        "\n\nYou can ask a follow-up question "
        "about this meal."
    )

    return message


def assess_food(session, food):

    result = request_android(
        "nutrition",
        food_name=food
    )

    if result.get("status") == "unsupported_food":

        session["pending_food"] = None
        session["awaiting_correction"] = True
        session["nutrition"] = None

        return (
            "This food is not supported by my "
            "offline nutrition database.\n"
            "Please enter another food name "
            "or send a new photograph."
        )

    if result.get("status") != "ok":

        return (
            "Nutrition assessment could not "
            "be completed. Please try again."
        )

    session["pending_food"] = None
    session["awaiting_correction"] = False
    session["nutrition"] = result

    return format_nutrition(result)


def handle_message(sender, text="", image=None):

    sender = str(sender).strip()
    text = str(text or "").strip()
    command = text.upper()

    if not sender:
        raise ValueError("Sender is required")

    with SESSION_LOCK:

        session = SESSIONS.setdefault(
            sender,
            new_session()
        )

        if command in {"RESET", "CANCEL"}:

            SESSIONS[sender] = new_session()

            return (
                "Conversation cleared. "
                "Send a new food photograph "
                "or nutrition question."
            )

        if command in {
            "START", "HELP", "HI", "HELLO"
        } and image is None:

            return WELCOME

        if command == "STATUS":

            pending = session["pending_food"]
            nutrition = session["nutrition"]

            if pending:

                return (
                    f"Waiting for confirmation: {pending}"
                )

            if session["awaiting_correction"]:

                return "Waiting for a corrected food name."

            if nutrition:

                return (
                    "Current meal: "
                    + nutrition["food_name"]
                )

            return "Ready for a new food image or question."

        if image is not None:

            session.update(new_session())

            result = request_android(
                "recognize",
                image=image
            )

            if result.get("status") != "ok":

                return (
                    "Food recognition failed. "
                    "Please try another photograph."
                )

            food = result["food_name"]

            session["pending_food"] = food

            return (
                "*FreshPlate Food Recognition*\n\n"
                f"This looks like *{food.title()}*.\n\n"
                "Is this correct?\n"
                "Reply YES, NO, or enter "
                "the correct food name."
            )

        if session["pending_food"]:

            if command in {
                "YES", "Y", "CORRECT"
            }:

                return assess_food(
                    session,
                    session["pending_food"]
                )

            if command in {
                "NO", "N", "WRONG"
            }:

                session["pending_food"] = None
                session["awaiting_correction"] = True

                return (
                    "Please enter the correct food name."
                )

            if text:

                return assess_food(session, text[:100])

        if session["awaiting_correction"]:

            if not text or command in {"YES", "NO"}:

                return "Please enter a food name."

            return assess_food(session, text[:100])

        if not text:

            return WELCOME

        if command in {"YES", "NO", "CORRECT", "WRONG"}:

            return (
                "There is no pending food confirmation. "
                "Please send a food photograph."
            )

        if command.startswith("NUTRITION "):

            session.update(new_session())

            return assess_food(
                session,
                text[10:].strip()[:100]
            )

        result = ask_llama(
            text,
            session["nutrition"]
        )

        if result.get("status") != "ok":

            return (
                "The on-device assistant is unavailable. "
                "Please try again."
            )

        answer = result["answer"]

        return (
            "*FreshPlate AI Explanation*\n\n"
            + answer
            + "\n\nAI-generated general information. "
            "Not medical advice. Nutritional estimates "
            "may vary with ingredients and portion size."
        )
