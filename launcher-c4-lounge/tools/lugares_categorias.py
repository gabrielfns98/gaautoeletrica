# Categorias da base aberta de lugares (Overture Maps, taxonomia "taxonomy.primary" e
# "basic_category") em português, para mostrar no resultado e para achar por tipo:
# quem busca "borracharia" ou "posto" acha os lugares desse tipo mesmo sem a palavra no nome.
#
# Cada linha: (rótulo, palavras extras de busca, códigos da Overture).
# As palavras do rótulo também valem na busca. Códigos sem linha aqui ficam sem rótulo.

CATEGORIAS = [
    # ---------------------------------------------------------------- carro
    ("Oficina mecânica", "oficina mecanica mecanico autocenter auto center",
     "automotive_repair truck_repair auto_company"),
    ("Serviço automotivo", "oficina", "automotive_service auto_customization"),
    ("Pneus e borracharia", "borracharia borracheiro pneu pneus", "tire_dealer_and_repair"),
    ("Estética automotiva", "estetica automotiva polimento lavagem", "auto_detailing"),
    ("Lava-jato", "lava jato lavajato lavacar lava rapido lavagem", "car_wash"),
    ("Autopeças", "autopecas auto pecas pecas", "auto_parts_store vehicle_parts_store"),
    ("Funilaria e pintura", "funilaria lanternagem pintura", "auto_body_shop"),
    ("Vidros automotivos", "vidro vidros parabrisa", "auto_glass_service"),
    ("Som automotivo", "som acessorios", "car_stereo_store"),
    ("Troca de óleo", "oleo lubrificantes", "oil_change_station"),
    ("Concessionária de carros", "concessionaria revenda carros veiculos", "auto_dealer"),
    ("Carros seminovos", "seminovos usados revenda carros veiculos", "used_auto_dealer"),
    ("Loja de motos", "moto motos concessionaria", "motorcycle_dealer"),
    ("Oficina de motos", "moto motos oficina mecanica", "motorcycle_repair"),
    ("Posto de combustível", "posto postos gasolina combustivel etanol alcool diesel abastecer",
     "gas_station fueling_station"),
    ("Carregador de carro elétrico", "carregador eletroposto recarga eletrico",
     "ev_charging_station"),
    ("Estacionamento", "estacionamento", "parking"),
    ("Aluguel de carros", "locadora aluguel", "car_rental_service"),
    ("Guincho", "guincho reboque", "towing_service"),
    ("Autoescola", "autoescola auto escola cfc", "driving_school"),
    ("Detran", "detran ciretran vistoria", "department_of_motor_vehicles"),
    ("Táxi", "taxi", "taxi_service"),
    ("Rodoviária", "rodoviaria onibus terminal", "bus_station"),
    ("Estação de trem e metrô", "estacao metro trem", "train_station"),
    ("Aeroporto", "aeroporto", "airport"),
    # ---------------------------------------------------------------- comida
    ("Restaurante", "restaurante comida almoco",
     "restaurant brazilian_restaurant portuguese_restaurant latin_american_restaurant "
     "middle_eastern_restaurant health_food_restaurant italian_restaurant mexican_restaurant "
     "arabian_restaurant vegetarian_restaurant buffet_restaurant casual_eatery"),
    ("Pizzaria", "pizzaria pizza", "pizza_restaurant"),
    ("Hamburgueria", "hamburgueria hamburguer lanche burger", "burger_restaurant"),
    ("Lanchonete", "lanchonete lanche lanches", "fast_food_restaurant sandwich_shop diner"),
    ("Cachorro-quente", "cachorro quente hot dog lanche", "hot_dog_restaurant"),
    ("Food truck", "foodtruck lanche", "food_truck_stand"),
    ("Churrascaria", "churrascaria churrasco", "barbecue_restaurant steakhouse"),
    ("Restaurante japonês", "japones sushi temaki", "sushi_restaurant japanese_restaurant"),
    ("Restaurante chinês", "chines china", "chinese_restaurant"),
    ("Frutos do mar", "peixe frutos mar", "seafood_restaurant"),
    ("Frango assado", "frango galeteria", "chicken_restaurant"),
    ("Bar", "bar boteco choperia chopp", "bar pub beer_bar cocktail_bar lounge beer_garden gastropub "
     "hookah_bar sports_bar wine_bar"),
    ("Padaria", "padaria panificadora pao", "bakery"),
    ("Sorveteria", "sorveteria sorvete acai", "ice_cream_shop gelato_shop frozen_yoghurt_shop"),
    ("Cafeteria", "cafe cafeteria", "coffee_shop cafe cafeteria tea_room"),
    ("Doceria", "doceria doces confeitaria bolo bolos", "dessert_shop candy_store chocolatier "
     "patisserie_cake_shop cupcake_shop"),
    ("Sucos e açaí", "suco sucos acai", "smoothie_juice_bar juice_bar"),
    ("Açougue", "acougue carne carnes", "butcher_shop"),
    ("Peixaria", "peixaria peixe", "fishmonger"),
    ("Buffet", "buffet festa", "caterer"),
    ("Marmitaria e delivery", "delivery marmita marmitex", "food_delivery_service"),
    ("Empório", "emporio", "delicatessen specialty_foods_store"),
    ("Cervejaria", "cervejaria cerveja", "brewery"),
    ("Vinícola", "vinicola vinho", "winery"),
    # ---------------------------------------------------------------- compras
    ("Mercado", "mercado mercearia supermercado", "grocery_store supermarket"),
    ("Supermercado e atacado", "supermercado atacado atacadista hipermercado mercado",
     "superstore warehouse_club_store discount_store"),
    ("Conveniência", "conveniencia", "convenience_store"),
    ("Hortifrúti", "hortifruti sacolao feira verdura verduras fruta frutas",
     "produce_store farmers_market"),
    ("Distribuidora de bebidas", "bebidas distribuidora adega", "liquor_store"),
    ("Alimentos e bebidas", "alimentos", "food_and_beverage_store food_beverage_distributor "
     "food_and_drink bottled_water_company"),
    ("Farmácia", "farmacia drogaria remedio remedios", "pharmacy drugstore pharmacy_and_drug_store"),
    ("Loja de roupas", "roupas roupa moda boutique",
     "clothing_store womens_clothing_store mens_clothing_store childrens_clothing_store "
     "fashion_and_apparel_store fashion_boutique lingerie_store swimwear_store sportswear_store "
     "uniform_store bridal_shop costume_store clothing_company"),
    ("Calçados", "calcados sapatos sapato tenis sapataria", "shoe_store"),
    ("Joias e acessórios", "joalheria joias relojoaria relogios bijuteria",
     "jewelry_store fashion_accessories_store"),
    ("Ótica", "otica oculos", "eyewear_store"),
    ("Móveis", "moveis colchoes colchao", "furniture_store mattress_store"),
    ("Material de construção", "material construcao ferragens ferragista madeireira",
     "building_supply_store hardware_store home_improvement_store lumber_store granite_supplier "
     "metal_supplier hardware_home_and_garden_store"),
    ("Eletrônicos", "eletronicos eletrodomesticos informatica",
     "electronics_store computer_store appliance_store electronic_equipment_supplier"),
    ("Loja de celulares", "celular celulares assistencia", "mobile_phone_store"),
    ("Pet shop", "pet petshop racao banho tosa", "pet_store animal_and_pet_store reptile_store "
     "pet_groomer animal_or_pet_service"),
    ("Veterinário", "veterinario veterinaria", "veterinarian"),
    ("Flores e presentes", "floricultura flores presentes", "flowers_and_gifts_store gift_shop"),
    ("Cosméticos", "cosmeticos perfumaria", "beauty_supply_store personal_care_and_beauty_store "
     "cosmetics_and_fragrance_store hair_supply_store beauty_product_supplier"),
    ("Loja de departamentos", "magazine departamentos", "department_store"),
    ("Loja", "loja", "shopping"),
    ("Shopping", "shopping", "shopping_mall"),
    ("Armarinho e artesanato", "armarinho aviamentos tecidos artesanato",
     "arts_crafts_and_hobby_store fabric_store"),
    ("Artigos para festa", "festa festas", "party_supply_store"),
    ("Artigos esportivos", "esportes esportivos", "sporting_goods_store"),
    ("Bicicletaria", "bicicletaria bicicleta bicicletas bike", "bike_store bike_repair_maintenance"),
    ("Brinquedos", "brinquedos", "toy_store"),
    ("Papelaria", "papelaria", "office_supply_store"),
    ("Tabacaria", "tabacaria", "tobacco_shop"),
    ("Produtos naturais", "natural naturais suplementos", "health_food_store vitamin_and_supplement_store"),
    ("Casa e decoração", "decoracao utilidades cama mesa banho",
     "home_goods_store linen_store carpet_store lighting_store"),
    ("Brechó", "brecho usados", "second_hand_store"),
    ("Plantas e jardinagem", "plantas jardinagem floricultura", "nursery_and_gardening_store"),
    ("Instrumentos musicais", "instrumentos musica", "musical_instrument_store"),
    ("Games", "games videogame", "video_game_store"),
    ("Banca de revistas", "banca jornal revistas", "newspaper_and_magazines_store"),
    ("Lotérica", "loterica loteria", "lottery_vendor"),
    ("Caça e pesca", "pesca", "hunting_and_fishing_store"),
    ("Vidraçaria", "vidracaria vidros vidro", "glass_and_mirror_sales_service"),
    ("Produtos hospitalares", "hospitalar", "medical_supply_store b2b_surgical_appliances_and_supplies"),
    # ---------------------------------------------------------------- beleza
    ("Salão de beleza", "salao beleza cabeleireiro cabeleireira manicure",
     "beauty_salon hair_salon nail_salon makeup_artist skin_care_and_makeup waxing hair_removal "
     "laser_hair_removal tanning_salon personal_or_beauty_service"),
    ("Barbearia", "barbearia barbeiro", "barber"),
    ("Estética e spa", "estetica spa massagem", "spa medical_spa massage_therapy"),
    ("Tatuagem", "tatuagem tattoo piercing", "tattoo_and_piercing"),
    # ---------------------------------------------------------------- saúde
    ("Hospital", "hospital pronto socorro emergencia", "hospital emergency_department"),
    ("Posto de saúde", "saude ubs upa posto", "public_health_clinic"),
    ("Dentista", "dentista odontologia odonto", "dental_clinic orthodontics cosmetic_dentistry "
     "pediatric_dentistry oral_and_maxillofacial_surgery general_dentistry"),
    ("Clínica médica", "clinica medico medica consultorio",
     "doctors_office health_care outpatient_care_facility primary_care_or_general_clinic "
     "medical_service_organization specialized_health_care dermatology cardiology orthopedics "
     "pediatric_clinic obstetrics_and_gynecology urology psychiatry ear_nose_and_throat surgery "
     "plastic_and_reconstructive_surgery vision_or_eye_care_clinic optometry "
     "reproductive_perinatal_and_womens_care occupational_safety"),
    ("Laboratório", "laboratorio exames exame", "laboratory laboratory_testing "
     "diagnostics_imaging_or_lab_service"),
    ("Fisioterapia", "fisioterapia fisioterapeuta", "physical_therapy physical_medicine_and_rehabilitation "
     "chiropractic acupuncture speech_therapy podiatry"),
    ("Psicólogo", "psicologo psicologa psicologia terapia", "psychology counseling psychotherapy "
     "behavioral_or_mental_health_clinic"),
    ("Nutricionista", "nutricionista nutricao", "nutrition_service weight_loss_center"),
    ("Terapias naturais", "terapia terapias", "naturopathic_medicine"),
    ("Casa de repouso", "asilo repouso idosos", "retirement_home"),
    # ---------------------------------------------------------------- esporte
    ("Academia", "academia musculacao", "gym fitness_trainer"),
    ("Pilates e yoga", "pilates yoga", "pilates_studio yoga_studio"),
    ("Artes marciais", "luta lutas jiu jitsu karate muay", "martial_arts_club"),
    ("Esporte", "quadra campo estadio futebol", "sports_and_recreation sport_or_fitness_facility "
     "soccer_field stadium_arena soccer_stadium swimming_pool gymnastics_center"),
    # ---------------------------------------------------------------- hospedagem
    ("Hotel e pousada", "hotel pousada hospedagem", "hotel lodging inn hostel bed_and_breakfast resort"),
    ("Motel", "motel", "motel"),
    ("Aluguel por temporada", "temporada aluguel", "holiday_rental_home service_apartment"),
    ("Camping", "camping", "campground"),
    # ---------------------------------------------------------------- serviços
    ("Imobiliária", "imobiliaria imoveis corretor", "real_estate_service real_estate_agent "
     "property_management commercial_real_estate home_developer housing_or_property_service"),
    ("Condomínio", "condominio", "condominium"),
    ("Advogado", "advogado advogada advocacia juridico", "attorney_or_law_firm legal_service "
     "employment_law criminal_defense_law divorce_and_family_law"),
    ("Contabilidade", "contador contabilidade contabil", "accountant"),
    ("Cartório", "cartorio", "notary_public"),
    ("Banco", "banco agencia", "bank_or_credit_union bank credit_union"),
    ("Caixa eletrônico", "caixa eletronico 24h", "atm"),
    ("Serviços financeiros", "financeira credito emprestimo", "financial_service installment_loans "
     "financial_advising investing"),
    ("Seguros", "seguro seguros seguradora corretora", "insurance_agency"),
    ("Gráfica", "grafica impressao", "printing_service t_shirt_printing_service sign_making"),
    ("Informática", "informatica assistencia tecnica computador notebook",
     "it_service_and_computer_repair computer_coaching"),
    ("Assistência técnica", "assistencia tecnica conserto", "appliance_repair_service"),
    ("Fotografia", "fotografo fotografia", "event_photography_service"),
    ("Festas e eventos", "festas festa eventos salao", "party_and_event_planning event_venue"),
    ("Lavanderia", "lavanderia", "laundromat dry_cleaning"),
    ("Chaveiro", "chaveiro chaves", "key_and_locksmith"),
    ("Costureira", "costura costureira ajustes", "sewing_and_alterations"),
    ("Sapataria", "sapateiro conserto", "shoe_repair"),
    ("Funerária", "funeraria", "funeral_service"),
    ("Agência de viagens", "viagens turismo", "travel_service tour_operator"),
    ("Correios", "correios agencia", "post_office"),
    ("Transportadora", "transportadora frete entregas", "freight_and_cargo_service shipping_center"),
    ("Guarda-móveis", "guarda moveis", "storage_facility"),
    ("Agência de empregos", "empregos emprego", "employment_agency"),
    ("Dedetizadora", "dedetizadora dedetizacao", "pest_control_service"),
    ("Eletricista", "eletricista", "electrician"),
    ("Ar-condicionado", "ar condicionado refrigeracao", "hvac_service commercial_refrigeration"),
    ("Energia solar", "solar energia", "solar_installation"),
    ("Construção e reformas", "construtora reformas obras pedreiro",
     "building_or_construction_service contractor home_service home_cleaning pool_cleaning painting "
     "carpenter landscaping masonry_concrete furniture_assembly home_security fire_protection_service"),
    ("Engenharia e arquitetura", "engenharia arquitetura arquiteto engenheiro",
     "engineering_service architectural_designer interior_design design_service"),
    ("Marketing e publicidade", "marketing publicidade", "marketing_agency advertising_agency "
     "internet_marketing_service b2b_advertising_and_marketing_service graphic_designer"),
    ("Tecnologia", "tecnologia software", "software_development information_technology_company "
     "computer_hardware_company"),
    ("Internet e telefonia", "internet provedor telefonia", "telecommunications_company "
     "internet_service_provider"),
    ("Indústria", "industria fabrica", "manufacturer industrial_equipment_manufacturer metal_fabricator "
     "chemical_plant textile_manufacturer plastics_company jewelry_and_watches_manufacturer "
     "industrial_company commercial_industrial machine_shop pharmaceutical_company"),
    ("Empresa", "empresa escritorio", "b2b_service corporate_or_business_office "
     "b2b_business_management_service professional_service"),
    ("Agropecuária", "fazenda sitio agropecuaria agro", "agricultural_service agriculture farm "
     "livestock_breeder agricultural_cooperative"),
    ("Reciclagem", "reciclagem", "recycling_center garbage_collection_service"),
    ("Coworking", "coworking", "coworking_space"),
    ("Água, luz e energia", "energia agua", "energy_company public_utility "
     "b2b_energy_and_utility_service"),
    ("Mídia e rádio", "radio jornal", "broadcasting_media_production radio_station "
     "media_news_company music_production"),
    # ---------------------------------------------------------------- educação
    ("Escola", "escola colegio", "elementary_school school high_school middle_school private_school "
     "public_school education specialty_school campus_building place_of_learning"),
    ("Creche e educação infantil", "creche escolinha", "preschool day_care_preschool"),
    ("Faculdade", "faculdade universidade", "college_university"),
    ("Escola de idiomas", "ingles idiomas espanhol", "language_school"),
    ("Cursos", "curso cursos", "music_school art_school cosmetology_school "
     "vocational_and_technical_school tutoring_service test_preparation"),
    ("Biblioteca", "biblioteca", "library"),
    # ---------------------------------------------------------------- religião
    ("Igreja", "igreja templo paroquia", "christian_place_of_worship protestant_place_of_worship "
     "roman_catholic_place_of_worship pentecostal_place_of_worship baptist_place_of_worship "
     "religious_organization"),
    # ---------------------------------------------------------------- governo
    ("Órgão público", "publico", "government_office community_and_government"),
    ("Prefeitura", "prefeitura", "town_hall"),
    ("Fórum", "forum tribunal justica", "courthouse"),
    ("Polícia", "policia delegacia", "police_station"),
    ("Bombeiros", "bombeiros", "fire_station"),
    ("Associação", "associacao ong instituto", "social_or_community_service charity_organization "
     "non_governmental_association labor_union political_organization "
     "environmental_conservation_organization community_center"),
    ("Área militar", "quartel exercito", "military_site"),
    # ---------------------------------------------------------------- lazer
    ("Local histórico", "historico", "historic_site"),
    ("Praça e parque", "praca parque", "park public_plaza"),
    ("Praia", "praia", "beach"),
    ("Natureza", "lago cachoeira serra", "lake waterfall mountain"),
    ("Museu e cultura", "museu cultura galeria", "museum history_museum art_gallery cultural_center"),
    ("Cinema", "cinema", "movie_theater"),
    ("Teatro", "teatro", "theatre_venue auditorium"),
    ("Casa de shows", "show shows balada boate", "music_venue dance_club"),
    ("Parque de diversões", "diversoes aquatico", "amusement_park water_park"),
    ("Lazer", "lazer", "arts_and_entertainment"),
    ("Pesqueiro", "pesqueiro pesca", "fishing_club"),
]


def tabela():
    """Lista (rótulo, palavras) na ordem do arquivo e mapa código -> número da categoria (1...)."""
    rotulos, mapa = [], {}
    for i, (rotulo, palavras, codigos) in enumerate(CATEGORIAS):
        rotulos.append((rotulo, palavras))
        for c in codigos.split():
            if c in mapa:
                raise ValueError(f"código repetido: {c}")
            mapa[c] = i + 1
    return rotulos, mapa
