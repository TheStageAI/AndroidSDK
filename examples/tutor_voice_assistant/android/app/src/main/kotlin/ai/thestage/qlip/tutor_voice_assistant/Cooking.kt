package ai.thestage.qlip.tutor_voice_assistant

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

// The recipe app's own state for cooking mode: the open recipe, the
// current step, timers and amounts. Ordinary app code; the tools in
// CookingAgent.kt call it. Every answer is a short JSON for the model.

data class Ingredient(val name: String, val amount: Double, val unit: String)

data class Recipe(
    val title: String,
    val serves: Int,
    val ingredients: List<Ingredient>,
    val steps: List<String>,
)

val lemonSpaghetti = Recipe(
    title = "Lemon butter spaghetti",
    serves = 4,
    ingredients = listOf(
        Ingredient("spaghetti", 400.0, "g"),
        Ingredient("butter", 60.0, "g"),
        Ingredient("lemon", 1.0, ""),
        Ingredient("parmesan", 50.0, "g"),
    ),
    steps = listOf(
        "Bring a large pot of salted water to a boil.",
        "Cook the spaghetti for 8 minutes.",
        "Melt the butter in a pan and add the lemon zest.",
        "Toss the pasta with the butter, lemon juice and parmesan.",
    ),
)

/** [onScreen] tells the UI what changed: the step or a timer. */
class Cooking(
    val recipe: Recipe,
    private val scope: CoroutineScope,
    private val onScreen: (Map<String, Any?>) -> Unit,
) {
    @Volatile var step = 0
        private set
    private var timer: Job? = null

    // go_to_step: next, previous or repeat
    @Synchronized
    fun go(which: String): String {
        step = when (which) {
            "next" -> minOf(step + 1, recipe.steps.lastIndex)
            "previous" -> maxOf(step - 1, 0)
            else -> step
        }
        onScreen(mapOf("step" to step))
        return JSONObject(
            mapOf(
                "step" to step + 1,
                "of" to recipe.steps.size,
                "text" to recipe.steps[step],
            )
        ).toString()
    }

    /** The cook tapped Back / Next on screen. */
    @Synchronized
    fun show(index: Int) {
        step = index.coerceIn(0, recipe.steps.lastIndex)
    }

    // set_timer: a real app schedules a notification instead, so the
    // timer rings with the app in the background
    fun startTimer(minutes: Int): String {
        if (minutes <= 0) {
            return JSONObject(mapOf("error" to "minutes must be more than 0"))
                .toString()
        }
        timer?.cancel()
        timer = scope.launch {
            for (left in minutes * 60 downTo 1) {
                onScreen(mapOf("timer_left_s" to left))
                delay(1000)
            }
            onScreen(mapOf("timer_left_s" to 0, "timer_done" to true))
        }
        return JSONObject(mapOf("timer" to "started", "minutes" to minutes))
            .toString()
    }

    // ingredient_amount: computed here, never by the model
    fun amount(name: String, servings: Int): String {
        val key = name.lowercase()
        val item = recipe.ingredients.firstOrNull { key.contains(it.name) }
            ?: return JSONObject(mapOf("error" to "$name is not in this recipe"))
                .toString()
        val scaled = item.amount * servings / recipe.serves
        val rounded = Math.round(scaled * 10) / 10.0
        val amount: Any = if (rounded % 1.0 == 0.0) rounded.toLong() else rounded
        return JSONObject(
            mapOf(
                "ingredient" to item.name,
                "amount" to amount,
                "unit" to item.unit,
                "servings" to servings,
            )
        ).toString()
    }

    fun stop() {
        timer?.cancel()
    }
}
