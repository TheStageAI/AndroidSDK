// The recipe app's own data and state for cooking mode: the open
// recipe, the current step, timers and amounts. Ordinary app code; the
// tools below call it (Step 5 of the tutorial, Flutter tab). Every
// answer is a short JSON string for the model.

import 'dart:async';
import 'dart:convert';

import 'package:thestage_android_sdk/thestage_android_sdk.dart';

class Ingredient {
  final String name;
  final double amount;
  final String unit;
  const Ingredient(this.name, this.amount, this.unit);
}

class Recipe {
  final String title;
  final int serves;
  final List<Ingredient> ingredients;
  final List<String> steps;
  const Recipe(this.title, this.serves, this.ingredients, this.steps);
}

const lemonSpaghetti = Recipe(
  'Lemon butter spaghetti',
  4,
  [
    Ingredient('spaghetti', 400, 'g'),
    Ingredient('butter', 60, 'g'),
    Ingredient('lemon', 1, ''),
    Ingredient('parmesan', 50, 'g'),
  ],
  [
    'Bring a large pot of salted water to a boil.',
    'Cook the spaghetti for 8 minutes.',
    'Melt the butter in a pan and add the lemon zest.',
    'Toss the pasta with the butter, lemon juice and parmesan.',
  ],
);

// What the model reads about the kitchen and the open recipe
String kitchen(Recipe r, int step) =>
    "You are the cooking mode of a recipe app. The cook's hands are busy.\n"
    'Answer in one short sentence.\n'
    'For steps, timers and amounts, always call a tool, every time:\n'
    'go_to_step, set_timer, ingredient_amount. Never compute or guess\n'
    'amounts yourself; say them in the units the tool returns.\n'
    'The open recipe is ${r.title}, serves ${r.serves}. '
    'The cook is on step ${step + 1}.';

/// [on_screen] runs when the step or the timer changes.
class Cooking {
  Cooking(this.recipe, this.on_screen);

  final Recipe recipe;
  final void Function() on_screen;
  int step = 0;
  int? timer_left;
  Timer? _timer;

  // go_to_step: next, previous or repeat
  String go(String which) {
    final last = recipe.steps.length - 1;
    if (which == 'next') step = (step + 1).clamp(0, last);
    if (which == 'previous') step = (step - 1).clamp(0, last);
    on_screen();
    return jsonEncode({
      'step': step + 1,
      'of': recipe.steps.length,
      'text': recipe.steps[step],
    });
  }

  // set_timer: a real app schedules a notification instead, so the
  // timer rings with the app in the background
  String start_timer(int minutes) {
    if (minutes <= 0) {
      return jsonEncode({'error': 'minutes must be more than 0'});
    }
    _timer?.cancel();
    timer_left = minutes * 60;
    _timer = Timer.periodic(const Duration(seconds: 1), (t) {
      timer_left = timer_left! - 1;
      if (timer_left! <= 0) t.cancel();
      on_screen();
    });
    on_screen();
    return jsonEncode({'timer': 'started', 'minutes': minutes});
  }

  // ingredient_amount: computed here, never by the model
  String amount(String name, int servings) {
    final key = name.toLowerCase();
    final matches = recipe.ingredients.where((i) => key.contains(i.name));
    if (matches.isEmpty) {
      return jsonEncode({'error': '$name is not in this recipe'});
    }
    final item = matches.first;
    final scaled = (item.amount * servings / recipe.serves * 10).round() / 10;
    return jsonEncode({
      'ingredient': item.name,
      'amount': scaled == scaled.roundToDouble() ? scaled.toInt() : scaled,
      'unit': item.unit,
      'servings': servings,
    });
  }

  void stop() => _timer?.cancel();

  // Step 5: the three tools, run in Dart when the model calls them
  List<TSAgentTool> tools() => [
        TSAgentTool(
          name: 'go_to_step',
          description: 'Move through the recipe and return the '
              'step to read out. which: next, previous or repeat.',
          parameters: const {
            'type': 'object',
            'properties': {
              'which': {
                'type': 'string',
                'enum': ['next', 'previous', 'repeat'],
              },
            },
            'required': ['which'],
          },
          handler: (args) => go(args['which'] as String? ?? 'repeat'),
        ),
        TSAgentTool(
          name: 'set_timer',
          description: 'Start a kitchen timer for some minutes.',
          parameters: const {
            'type': 'object',
            'properties': {
              'minutes': {'type': 'integer'},
            },
            'required': ['minutes'],
          },
          handler: (args) =>
              start_timer((args['minutes'] as num?)?.toInt() ?? 0),
        ),
        TSAgentTool(
          name: 'ingredient_amount',
          description: 'Amount of one ingredient of this recipe '
              'for a number of servings.',
          parameters: const {
            'type': 'object',
            'properties': {
              'ingredient': {'type': 'string'},
              'servings': {'type': 'integer'},
            },
            'required': ['ingredient', 'servings'],
          },
          handler: (args) => amount(
            args['ingredient'] as String? ?? '',
            (args['servings'] as num?)?.toInt() ?? 4,
          ),
        ),
      ];
}
