# Subjects the scan can make a new category for (docs/NEW_CATEGORIES.md): key -> descriptions the
# picture model matches each photo against. Names and icons are in domain/NewCategories.kt (same keys).
# Only subjects that were tested on labelled photos and that no built-in Smart Category covers.
# Keys are stored on the phone, so never change one. After an edit, run make_subjects.py.
S={
 'dogs':['a photo of a dog', 'a photo of a puppy', 'a close-up photo of a dog'],
 'cats':['a photo of a cat', 'a photo of a kitten', 'a photo of a cat sleeping'],
 'birds':['a photo of a bird', 'a photo of a bird on a branch', 'a photo of a hen or rooster', 'a photo of ducks'],
 'cattle':['a photo of a cow', 'a photo of a buffalo', 'a photo of a goat', 'a photo of sheep'],
 'horses':['a photo of a horse', 'a person riding a horse'],
 'elephants':['a photo of an elephant'],
 'monkeys':['a photo of a monkey', 'a photo of an ape'],
 'wild_animals':['a photo of a lion', 'a photo of a tiger', 'a photo of a bear', 'a photo of a zebra', 'a photo of a giraffe', 'a photo of a deer', 'a photo of a wild animal'],
 'rabbits':['a photo of a rabbit', 'a photo of a hamster or guinea pig'],
 'fish':['a photo of a fish', 'a photo of an aquarium', 'an underwater photo', 'a photo of a crab or lobster'],
 'insects':['a photo of a butterfly', 'a macro photo of an insect', 'a photo of a beetle', 'a photo of a spider'],
 'reptiles':['a photo of a snake', 'a photo of a lizard', 'a photo of a turtle', 'a photo of a frog'],
 'cars':['a photo of a car', 'a photo of a parked car', 'a photo of a car interior', 'a photo of a sports car'],
 'motorbikes':['a photo of a motorcycle', 'a photo of a motor scooter'],
 'bicycles':['a photo of a bicycle', 'a photo of a mountain bike'],
 'trucks':['a photo of a bus', 'a photo of a truck', 'a photo of a tractor', 'a photo of a van'],
 'trains':['a photo of a train', 'a photo of a locomotive', 'a photo of a railway station'],
 'planes':['a photo of an aeroplane', 'a photo of an airliner on the runway'],
 'boats':['a photo of a boat', 'a photo of a ship', 'a photo of a canoe on the water'],
 'rooms':['a photo of a living room', 'a photo of a bedroom', 'a photo of a sofa', 'a photo of wooden furniture', 'a photo of a wardrobe'],
 'kitchens':['a photo of a kitchen', 'a photo of a stove', 'a photo of a refrigerator', 'a photo of kitchen appliances'],
 'bathrooms':['a photo of a bathroom', 'a photo of a toilet', 'a photo of a wash basin'],
 'clothes':['a photo of clothes', 'a product photo of a shirt', 'a photo of a dress', 'a photo of clothes on a hanger', 'a photo of a saree'],
 'shoes':['a photo of shoes', 'a photo of sandals', 'a product photo of sneakers'],
 'bags':['a photo of a handbag', 'a photo of a backpack', 'a photo of a purse or wallet'],
 'jewellery':['a photo of jewellery', 'a photo of a necklace', 'a photo of gold earrings and bangles'],
 'watches':['a photo of a wrist watch', 'a photo of a wall clock'],
 'toys':['a photo of a teddy bear', 'a photo of soft toys'],
 'books':['a photo of a book cover', 'a photo of a bookshelf', 'a photo of a stack of books'],
 'instruments':['a photo of a guitar', 'a photo of a piano', 'a photo of a drum', 'a photo of a violin', 'a photo of a flute or trumpet'],
 'tools':['a photo of a hand tool', 'a photo of a hammer and screwdriver', 'a photo of nuts, bolts and screws', 'a photo of a power tool'],
 'bridges':['a photo of a bridge', 'a photo of a suspension bridge'],
 'snow':['a photo of a snowy landscape', 'a photo of people skiing', 'a photo of snowboarding'],
}

# Descriptions of prompts.py left out of the background: they are subjects here.
DROP={'a photo of an animal','a photo of a dog','a photo of a car','a photo of a room','a photo of a kitchen'}

# Broad homes for photos that fit no category at all (docs/NEW_CATEGORIES.md, domain/Homes.kt has the same keys).
# "other" holds what a photo of one of them is told apart from; those four were too often wrong, or are
# covered by built-in categories, so a photo that looks like one of them has no broad home.
H={
 'people':['a photo of a person','a photo of people','a portrait of a man','a portrait of a woman','a group photo of friends','a family photo','a photo of a child','a photo of a baby'],
 'animals':['a photo of an animal','a photo of a pet','a photo of a bird','a photo of a farm animal'],
 'vehicles':['a photo of a vehicle','a photo of a car','a photo of a motorcycle','a photo of a bus or truck','a photo of a train','a photo of a boat','a photo of an aeroplane'],
 'rooms':['a photo of a room','a photo of furniture','a photo of a kitchen','a photo of a bathroom','a photo of a bedroom','a photo of an office'],
 'outdoors':['a photo of a street','a photo of a building','a photo of a house','a photo of a road','a photo of a garden','a photo of a landscape','a photo of a park'],
 'other':[
  'a photo of an object','a close-up photo of an object','a product photo','a photo of tools','a photo of clothes','a photo of electronics',
  'a photo of food','a photo of a drink','a photo of fruit','a photo of people playing a sport',
  'a page of text','a screenshot','a poster with text','a drawing or illustration','a sign'],
}
