# The words "search by describing a photo" understands (docs/PHOTO_SEARCH.md). make_search.py turns them into
# app/src/main/assets/visual/search-v1.bin. Everyday nouns are added there from WordNet; this file holds what
# WordNet doesn't give: people, actions, scenes, Indian words, colours, and which words are combined in advance.
# A word may have its own descriptions (after "="), for words the picture model reads differently.

# People. No words for ethnicity, religion, looks or health: a picture must not be matched on those.
PEOPLE = '''person;people;man;woman;boy;girl;child;kid;baby;toddler;family;couple;friend;crowd;group;team;player;teacher;student;
doctor;nurse;police officer;soldier;farmer;chef;cook;waiter;driver;cyclist;runner;swimmer;surfer;skier;climber;hiker;dancer;singer;
musician;guitarist;drummer;photographer;artist;actor;bride;groom;fisherman;firefighter;worker;shopkeeper;tourist;king;queen;
santa claus;clown;athlete;cricketer;footballer=a photo of a football player;football player;cricket player;basketball player;
baseball player;tennis player;hockey player;goalkeeper;referee;grandmother;grandfather;old man;old woman;group of people;group photo;
family photo;selfie;portrait;face;hand;foot;hair;beard;smile=a photo of a smiling person;audience;traffic police'''

# Actions, usually "-ing".
ACTIONS = '''running;walking;jumping;swimming;sleeping;sitting;standing;eating;drinking;cooking;reading;writing;dancing;singing;
playing;fishing;climbing;rock climbing;hiking;trekking;camping;cycling;riding;driving;surfing;skiing;snowboarding;skating;
ice skating;skateboarding;diving;scuba diving;sailing;rowing;kayaking;rafting;boxing;wrestling;bowling;shopping;gardening;painting;
drawing;smiling;laughing;crying;hugging;kissing;clapping;waving;praying;working;studying;exercising;yoga;flying;fighting;
throwing;catching;kicking;pointing;posing;talking;blowing candles;cutting cake;playing guitar;playing football;playing cricket;
playing chess;playing cards;horse riding;weight lifting;paragliding;parasailing;bungee jumping'''

# Places, scenes, light, weather and events.
SCENES = '''beach;sea;ocean;lake;river;waterfall;pond;stream;island;mountain;hill;valley;desert;forest;jungle;rainforest;field;farm;
garden;park;playground;street;road;highway;bridge;tunnel;city;town;village;skyline;building;skyscraper;house;home;apartment;balcony;
roof;stairs;kitchen;bedroom;living room;bathroom;dining room;classroom;school;college;library;office;meeting room;hospital;airport;
railway station;train station;bus stop;metro station;petrol pump=a photo of a petrol station;petrol station;gas station;parking lot;
market;supermarket;shop;shopping mall;mall;restaurant;cafe;bar;hotel;swimming pool;pool;gym;stadium;museum;theatre;cinema;zoo;
aquarium;temple;church;mosque;palace;castle;fort;monument;statue;fountain;lighthouse;windmill;tower;ruins;cave;cliff;volcano;glacier;
harbour;port;dam;canal;coast;swamp;tea plantation;tea garden;coconut trees;palm trees;paddy field;rice field;backwaters=a photo of
kerala backwaters with palm trees;houseboat;taj mahal;eiffel tower;india gate;statue of liberty;great wall of china;pyramids;
sky;blue sky;cloud;clouds;sun;moon;full moon;stars;night sky;milky way;aurora;rainbow;lightning;storm;rain;snow;ice;fog;mist;wind;flood;
fire;campfire;smoke;sunset;sunrise;night;day;dawn;winter;autumn;spring;summer;underwater;aerial view;
city at night;street at night;wedding;birthday;birthday party;birthday cake;party;concert;festival;parade;graduation;
ceremony;christmas;christmas tree;halloween;easter;new year;fireworks;picnic;barbecue;conference;exhibition;fair;
carnival;circus;race;match;game;football match;cricket match;black and white=a black and white photo;close up=a close-up photo;
macro=a macro photo;reflection;shadow;silhouette;blurry=a blurry photo;abstract;drawing;painting;cartoon;poster;map;sign;
graffiti;mural;toy;water;grass;sand;rock;stone;wood;dirt;mud'''

# Words used in India, with descriptions the model knows.
INDIAN = '''auto=a photo of an auto rickshaw;auto rickshaw;rickshaw;autorickshaw=a photo of an auto rickshaw;
bike=a photo of a motorcycle|a photo of a bicycle;cycle=a photo of a bicycle;scooty=a photo of a motor scooter;two wheeler=a photo of a
motorcycle|a photo of a motor scooter;lorry=a photo of a truck;saree;sari=a photo of a saree;lehenga=a photo of a woman in a
lehenga;kurta=a photo of a man in a kurta;salwar=a photo of a woman in a salwar kameez;dhoti=a photo of a man in a white dhoti;
mundu=a photo of a man in a white dhoti;turban;bindi;bangles;mehndi=a photo of henna on hands;henna=a photo of henna on hands;
mangalsutra=a photo of an indian gold necklace;dosa;idli;vada=a photo of indian vada fritters;samosa;pani puri;chaat;biryani;chapati=a photo of
chapati flatbread;roti=a photo of chapati flatbread;naan;paratha;puri=a photo of indian puri bread;thali;dal=a photo of a bowl of dal;
paneer;curry;fish curry;chicken curry;sambar;chutney;puttu=a photo of steamed rice cake puttu;appam;sadya=a photo of a meal on a
banana leaf;banana leaf;payasam=a photo of indian rice pudding;kheer=a photo of indian rice pudding;halwa;laddu=a photo of indian
sweet laddu;jalebi;gulab jamun;kulfi;lassi;chai=a photo of a cup of tea;tea;tender coconut=a photo of a green coconut drink;
jackfruit;mango;coconut;tiffin=a photo of a tiffin lunch box;diwali=a photo of diwali oil lamps;diya=a photo of diwali oil lamps;
holi=a photo of people covered in holi colour powder;onam=a photo of an onam flower carpet;pookalam=a photo of an onam flower
carpet;rangoli;kolam=a photo of a rangoli;vishu=a photo of vishu kani flowers and fruit;navratri=a photo of garba dance;
ganesh=a photo of a ganesha idol;ganesha=a photo of a ganesha idol;ganpati=a photo of a ganesha idol;krishna=a photo of a krishna
idol;shiva=a photo of a shiva statue;durga=a photo of a durga idol;puja=a photo of a hindu puja ceremony;pooja=a photo of a hindu
puja ceremony;idol=a photo of a god idol;eid=a photo of eid celebration;kathakali;bharatanatyam;theyyam;tabla;sitar;veena;
harmonium;mridangam;peacock;snake boat=a photo of a kerala snake boat race;cricket;cricket bat;kabaddi;carrom=a photo of a carrom board;ludo=a photo of a ludo
board game;pressure cooker;steel plates;ceiling fan;ration card=a photo of a printed card;gold;gold jewellery;jewellery;
mobile=a photo of a mobile phone;mobile phone;phone;smartphone;sofa;cot=a photo of a bed;almirah=a photo of a wardrobe;
neem tree;banyan tree;lotus;jasmine;marigold;hibiscus;rose;orchid;sunflower;lily;tulip;daisy;lavender'''

# Things people photograph, two words, or not in WordNet's concrete nouns.
THINGS = '''cup of coffee;cup of tea;glass of water;ice cream;hot dog;french fries;fried rice;fried chicken;cheese burger;burger;
sandwich;pizza;pasta;noodles;salad;soup;bread;cake;cupcake;chocolate;cookies;fruit;vegetable;food;breakfast;lunch;dinner;dessert;juice;beer;wine;
wine glass;cocktail;milk;egg;rice;meat;chicken;fish;prawns;crab;lobster;seafood;onion;tomato;potato;chilli;carrot;banana;apple;orange;grapes;
strawberry;watermelon;pineapple;lemon;papaya;pomegranate;sports car;race car;police car;fire truck;fire engine;ambulance;taxi;school bus;double decker bus;
steam train;speed boat;sailing boat;cruise ship;fishing boat;hot air balloon;balloon;kite;drone;helicopter;aeroplane;airplane;plane;fighter jet;
rocket;traffic light;traffic jam;traffic;stop sign;street light;teddy bear;soft toy;doll;lego;video game;game controller;board game;chess board;
playing cards;tennis racket;baseball bat;football;soccer ball;soccer;basketball;volleyball;badminton;tennis;table tennis;golf;hockey;ice hockey;
baseball;rugby;swimming;surfboard;skateboard;skis;snowboard;life jacket;helmet;sun glasses=a photo of sunglasses;sunglasses;
wedding dress;wedding ring;ring;necklace;earrings;tie;suit;jacket;shirt;t-shirt;jeans;dress;skirt;shorts;cap;hat;shoes;sneakers;
sandals;boots;high heels;socks;gloves;scarf;uniform;swimsuit;raincoat;umbrella;handbag;backpack;suitcase;wallet;watch;
tv;television;laptop;computer;keyboard;monitor;tablet;camera;headphones;speaker;microphone;printer;charger;remote control;washing machine;
fridge;refrigerator;microwave;oven;stove;mixer;water bottle;lunch box;candle;lamp;light bulb;chandelier;mirror;clock;alarm clock;
flower pot;potted plant;house plant;vase;bouquet;flower;flowers;tree;leaf;leaves;dead leaves;plant;bush;cactus;bamboo;mushroom;bird nest;
spider web;fish tank;bee;butterfly;dragonfly;puppy;kitten;dog;cat;rabbit;parrot;pigeon;crow;eagle;owl;duck;swan;hen;rooster;cow;
buffalo;goat;sheep;horse;camel;elephant;tiger;lion;leopard;monkey;deer;bear;panda;giraffe;zebra;crocodile;snake;lizard;turtle;frog;
squirrel;rat;whale;dolphin;shark;jellyfish;starfish;seashell;animal;pet;bird;insect;whiteboard;blackboard;notebook;book;bookshelf;newspaper;
magazine;pen;pencil;paint brush;easel;certificate;trophy;medal;flag;indian flag;money;coins;bank notes;credit card;qr code;barcode;x-ray;
medicine;syringe;first aid kit;wheelchair;baby stroller;pram;swing;slide;seesaw;trampoline;tent;sleeping bag;hammock;sand castle;snowman;sled;ladder;tool box;hose;hammer;
screwdriver;drill;saw;construction site;crane;excavator;tractor;solar panel;wind turbine;factory;machine;engine;wheel;tyre;number plate=a
photo of a car number plate;licence plate=a photo of a car number plate;dashboard;steering wheel;seat;bench;chair;table;desk;bed;
pillow;blanket;curtain;carpet;door;window;wall;floor;fence;gate;tile;brick wall;wooden table;garbage;dustbin;bucket;broom;gift;gift box;
greeting card;guitar;piano;drum;violin;flute;trumpet;vinyl record;motorcycle;motorbike;scooter;bicycle;bus;truck;van;car;train;boat;
ship;canoe;kayak;jeep;tank;gun;knife;sword;mask;costume;face paint;tattoo;tongue;ball;stick;toy car;bubble;soap bubbles'''

COLOURS = 'red;blue;green;yellow;black;white;brown;pink;orange;purple;grey;golden;silver'
# Each colour is combined in advance with each of these ("a photo of a red car"); two words added up lose the link.
COLOURED = '''car;bus;truck;van;train;boat;motorcycle;motorbike;bike;scooter;bicycle;jeep;auto rickshaw;shirt;t-shirt;dress;saree;jacket;hat;cap;
shoes;bag;umbrella;flower;rose;bird;dog;cat;horse;cow;house;building;door;wall;chair;sofa;ball;balloon;cake;apple;helmet;
phone;watch;suit;skirt;kurta;sky;leaf;fish;butterfly'''

# Who or what, combined in advance with where or with what ("a photo of a dog and snow").
WHO = 'man;woman;boy;girl;child;baby;people;family;couple;dog;cat'
WITH = '''beach;snow;water;pool;mountain;forest;grass;street;garden;park;boat;car;bicycle;motorcycle;horse;ball;table;tree;sunset;flower;
umbrella;hat;guitar;phone;camera;swing;slide;cake;food;book;sofa;bed;dog;cat;surfboard;skateboard;football;cricket;temple;
sunglasses;running;jumping;swimming;sleeping;sitting;eating;dancing;smiling;reading;playing;walking'''
