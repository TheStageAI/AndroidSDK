// Sample notes. The suggested queries use none of their words, except
// the invoice number, which the keyword search (FTS5) finds exactly.
class Note {
  final int id;
  final String title;
  final String body;
  const Note(this.id, this.title, this.body);
}

const sample_notes = [
  Note(1, 'Lake house', 'Router key is on the fridge, network BlueFern.'),
  Note(2, 'Anna', 'Pay Anna back 40 € for the concert tickets.'),
  Note(3, 'Car', 'Winter tyres at the garage on Elm Street, pick up by May.'),
  Note(4, 'Dentist', 'Cleaning on the 14th at 9:30, bring the insurance card.'),
  Note(5, 'Gift ideas', 'Mum likes orchids and crime novels.'),
  Note(6, 'Recipe', 'Lentil soup: onion, carrot, red lentils, cumin, 25 minutes.'),
  Note(7, 'Flight', 'Booking ref KX7Q2P, seat 14C, bag drop closes 45 min before.'),
  Note(8, 'Plants', 'Water the ficus every Sunday, the cactus once a month.'),
  Note(9, 'Gym', 'Membership renews on the 1st, cancel two weeks before.'),
  Note(10, 'Kids', 'School trip form due Friday, 12 € in cash.'),
  Note(11, 'Laptop', 'Warranty until March 2027, serial in the box under the bed.'),
  Note(12, 'Neighbour', 'Spare key with Mrs. Kowalski in flat 3.'),
  Note(13, 'Plumber', 'Invoice INV-2291, 180 €, pay by the 20th.'),
];

const suggested_queries = [
  'wifi password for the cabin',
  'money owed',
  'when is my flight',
  'who has my spare key',
  'INV-2291',
];
