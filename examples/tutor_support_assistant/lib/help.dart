// The help center that ships with the app: eight short articles.
// search_help embeds them once and answers from the closest ones.

class Article {
  const Article(this.id, this.title, this.body);
  final String id;
  final String title;
  final String body;
}

const articles = [
  Article(
    'late',
    'My order is late',
    'Check the live status in Orders. If the courier is more than '
        '20 minutes past the estimate, we refund the delivery fee '
        'automatically. You don\'t need to ask.',
  ),
  Article(
    'missing',
    'An item was missing',
    'Request a refund for the missing item within 48 hours of '
        'delivery. Pick the item in the order and confirm. A support '
        'agent reviews it within 24 hours.',
  ),
  Article(
    'wrong',
    'I got the wrong item',
    'Request a refund for the wrong item within 48 hours of '
        'delivery, and add a photo if you can. A support agent '
        'reviews it within 24 hours.',
  ),
  Article(
    'refund-time',
    'When will I get my refund?',
    'Approved refunds go back to the original payment method in 3 '
        'to 5 business days. Refunds to app credit are instant.',
  ),
  Article(
    'cancel',
    'Cancel an order',
    'You can cancel for free until the restaurant accepts the '
        'order. After that, cancelling is only possible if the '
        'restaurant agrees.',
  ),
  Article(
    'address',
    'Change the delivery address',
    'You can change the address until the courier picks up the '
        'order. Open the order and tap Address. After pickup, call '
        'the courier from the order screen.',
  ),
  Article(
    'allergens',
    'Allergens and ingredients',
    'Each restaurant lists allergens on its menu. For severe '
        'allergies, call the restaurant before ordering: kitchens may '
        'handle allergens.',
  ),
  Article(
    'charged-twice',
    'I was charged twice',
    'A second charge is usually a temporary hold that disappears '
        'within 3 business days. If it is still there after that, '
        'contact a human agent.',
  ),
];
