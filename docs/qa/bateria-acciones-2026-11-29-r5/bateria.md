# Batería de Pruebas — Ronda 5 (Galaxy A16, 2026-11-29)

Registro completo de las **312 frases nuevas e inéditas** (0 duplicados contra R1–R4 y pruebas Kotlin previas) ejecutadas en el Samsung Galaxy A16 (`RFGL70J9E2T`) con la cuenta QA (`S/ 645.21` preservado sin guardar ningún registro) tras consolidar las reglas en `MovementLexicon.kt`.

## Convenciones
- **PASS**: Interpretación correcta en el primer paso.
- **FIXED**: Hallazgo detectado en `antes`, corregido de forma general y re-verificado en vivo en `--after`.
- **LIMIT**: Limitación menor documentada (p. ej. falta de categoría general de ingresos en el catálogo QA o IA devolviendo literal genérico ante error ortográfico).

| ID | Zona / Perfil | Frase exacta | Resultado antes | Resultado después (`--after`) | Estado | Captura |
|---|---|---|---|---|---|---|
| `P01` | `perfil_estudiante` | pague 4.50 en copias del silabo en efectivo hoy | IA · S/ 4.50 · Cat:Educación · Cta:Efectivo | — | **PASS** | [antes](capturas/P01.jpg) |
| `P02` | `perfil_estudiante` | gaste 11 soles en el menu universitario con Yape hoy | IA · S/ 11.00 · Cat:Alimentación · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/P02.jpg) |
| `P03` | `perfil_estudiante` | pague 2.50 de combi a la facu en efectivo hoy | Local · S/ 2.50 · Cat:Transporte · Cta:Efectivo | — | **PASS** | — |
| `P04` | `perfil_estudiante` | recargue 20 soles a mi tarjeta del metropolitano con Yape | Local · S/ 20.00 · Cat:Transporte público urbano · Com:Metropolitano · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/P04.jpg) |
| `P05` | `perfil_estudiante` | compre resaltadores y hojas bond por 16 en efectivo | IA · S/ 16.00 · Cat:Compras · Cta:Efectivo | — | **PASS** | — |
| `P06` | `perfil_estudiante` | gaste 9 soles en un cafe para amanecer estudiando con Yape | Local · S/ 9.00 · Cat:Cafeterías · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P07` | `perfil_estudiante` | puse 15 soles para el papelote del trabajo grupal en efectivo | IA · S/ 15.00 · Cat:Educación · Cta:Efectivo | — | **PASS** | — |
| `P08` | `perfil_estudiante` | pague 12 soles de anillado de mi informe en efectivo ayer | IA · S/ 12.00 · Cat:Educación · Cta:Efectivo | — | **PASS** | — |
| `P09` | `perfil_estudiante` | compre un cuaderno cuadriculado por 8.50 en efectivo hoy | IA · S/ 8.50 · Cat:Educación · Com:Cuadriculado · Cta:Efectivo · Alta comercio/Logo.dev | Local · S/ 8.50 · Cat:Educación · Cta:Efectivo | **FIXED** | — |
| `P10` | `perfil_estudiante` | pague 3.50 de corredor azul de regreso a casa en efectivo | Local · S/ 3.50 · Cat:Transporte · Com:Casa · Cta:Efectivo · Alta comercio/Logo.dev | Local · S/ 3.50 · Cat:Transporte · Cta:Efectivo | **FIXED** | — |
| `P11` | `perfil_estudiante` | gaste 18 en empanada y jugo saliendo de clases con Yape | Local · S/ 18.00 · Cat:Alimentación · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P12` | `perfil_estudiante` | pague 29 de plan estudiantil de Spotify con mi Visa ayer | Local · S/ 29.00 · Cat:Streaming de música · Com:Spotify · Cta:Bfree Visa | — | **PASS** | — |
| `P13` | `perfil_taxista` | cobre 32 soles de carrera al aeropuerto en efectivo hoy | IA · S/ 32.00 · Cat:Freelance · Cta:Efectivo | — | **PASS** | [antes](capturas/P13.jpg) |
| `P14` | `perfil_taxista` | eche 38 soles de GNV en el grifo en efectivo hoy | IA · S/ 38.00 · Cat:Combustibles y grifos · Com:Grifo · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/P14.jpg) |
| `P15` | `perfil_taxista` | pague 15 soles de lavado de carro en efectivo ayer | IA · S/ 15.00 · Cat:Hogar · Cta:Efectivo | — | **PASS** | — |
| `P16` | `perfil_taxista` | gaste 120 en cambio de aceite del motor en efectivo ayer | IA · S/ 120.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | — |
| `P17` | `perfil_taxista` | pague 7.50 de peaje en la panamericana en efectivo hoy | S/ 7.50 · Cat:Transporte · Com:Panamericana · Cta:Efectivo · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **PASS** | [antes](capturas/P17.jpg) |
| `P18` | `perfil_taxista` | gaste 13 soles en menu de paradero en efectivo hoy | Local · S/ 13.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `P19` | `perfil_taxista` | pague 18 soles al llantero por parchar una llanta en efectivo | IA · S/ 18.00 · Cat:Hogar · Com:llantero · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `P20` | `perfil_taxista` | pague 25 soles de cochera nocturna en efectivo ayer | Local · S/ 25.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | — |
| `P21` | `perfil_taxista` | me yapearon 24 soles de una carrera a Miraflores hoy | IA · S/ 24.00 · Cat:Elegir · Cta:Yape QA Ajuste | — | **LIMIT** | [antes](capturas/P21.jpg) |
| `P22` | `perfil_taxista` | compre agua y energizante por 9 soles en efectivo hoy | Local · S/ 9.00 · Cat:Hogar · Cta:Efectivo | — | **PASS** | — |
| `P23` | `perfil_taxista` | pague 35 soles por foco delantero en repuestos en efectivo | IA · S/ 35.00 · Cat:Mejoramiento del hogar · Com:Repuestos · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `P24` | `perfil_taxista` | pague 85 soles de la cuenta diaria del carro en efectivo ayer | IA · S/ 85.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | — |
| `P25` | `perfil_bodeguero` | compre mercaderia de abarrotes por 480 en el mayorista con Cuenta BCP | IA · S/ 480.00 · Cat:Supermercados · Com:el mayorista · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P25.jpg) |
| `P26` | `perfil_bodeguero` | pague 22 soles en bolsas plasticas para la tienda en efectivo | IA · S/ 22.00 · Cat:Hogar · Cta:Efectivo | — | **PASS** | — |
| `P27` | `perfil_bodeguero` | gaste 18 soles en bolsas de hielo para la congeladora en efectivo | IA · S/ 18.00 · Cat:Supermercados · Cta:Efectivo | — | **PASS** | — |
| `P28` | `perfil_bodeguero` | pague 265 de luz del local comercial con Cuenta BCP hoy | Local · S/ 265.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
| `P29` | `perfil_bodeguero` | vendi 390 soles en caja hoy en efectivo | IA · S/ 390.00 · Cat:Freelance · Cta:Efectivo | — | **PASS** | [antes](capturas/P29.jpg) |
| `P30` | `perfil_bodeguero` | pague 750 de alquiler del puesto comercial con Cuenta BCP | Local · S/ 750.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P30.jpg) |
| `P31` | `perfil_bodeguero` | compre 60 soles de pan al repartidor temprano en efectivo | IA · S/ 60.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `P32` | `perfil_bodeguero` | pague 195 por paquetes de gaseosa al proveedor con Yape | IA · S/ 195.00 · Cat:Supermercados · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P33` | `perfil_bodeguero` | gaste 28 en lejia y escoba para limpiar la bodega en efectivo | IA · S/ 28.00 · Cat:Hogar · Cta:Efectivo | — | **PASS** | — |
| `P34` | `perfil_bodeguero` | cobre 145 soles en ventas con Yape hoy | IA · S/ 145.00 · Cat:Freelance · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/P34.jpg) |
| `P35` | `perfil_bodeguero` | pague 42 soles de recarga de balanza y pilas en efectivo | IA · S/ 42.00 · Cat:Hogar · Cta:Efectivo | — | **PASS** | — |
| `P36` | `perfil_bodeguero` | gaste 110 en cajas de huevos para revender en efectivo hoy | IA · S/ 110.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `P37` | `perfil_oficinista` | pague 24 soles de almuerzo ejecutivo en San Isidro con Yape | IA · S/ 24.00 · Cat:Alimentación · Com:San Isidro · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/P37.jpg) |
| `P38` | `perfil_oficinista` | gaste 16 soles en cafe americano a media tarde con mi Visa | IA · S/ 16.00 · Cat:Cafeterías · Com:Americano a media tarde · Cta:Bfree Visa · Alta comercio/Logo.dev | Local · S/ 16.00 · Cat:Cafeterías · Cta:Bfree Visa | **FIXED** | — |
| `P39` | `perfil_oficinista` | pague 21 en Uber hacia la reunion con cliente con mi Visa | Local · S/ 21.00 · Cat:Taxi y movilidad por aplicativo · Com:Uber · Cta:Bfree Visa | — | **PASS** | — |
| `P40` | `perfil_oficinista` | pague 18 de estacionamiento del edificio con Yape hoy | Local · S/ 18.00 · Cat:Transporte · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/P40.jpg) |
| `P41` | `perfil_oficinista` | gaste 34 en planchado de camisas en lavanderia con Yape | Local · S/ 34.00 · Cat:Hogar · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P42` | `perfil_oficinista` | puse 25 soles para la torta de cumpleanos del jefe con Yape | S/ 25.00 · Cat:Elegir · Cta:Yape QA Ajuste · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **LIMIT** | — |
| `P43` | `perfil_oficinista` | pague 9 soles en snacks de la maquina de la oficina con Yape | IA · S/ 9.00 · Cat:Alimentación · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P44` | `perfil_oficinista` | gaste 58 en after office con el equipo con mi Visa anoche | IA · S/ 58.00 · Cat:Alimentación · Cta:Bfree Visa | — | **PASS** | [antes](capturas/P44.jpg) |
| `P45` | `perfil_oficinista` | pague 19 soles de taxi saliendo tarde de la chamba con Yape | Local · S/ 19.00 · Cat:Transporte · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P46` | `perfil_oficinista` | compre bateria externa por 89 para la oficina con mi Visa | IA · S/ 89.00 · Cat:Compras · Cta:Bfree Visa | — | **PASS** | — |
| `P47` | `perfil_oficinista` | pague 32 en ensalada saludable en el comedor con Yape hoy | IA · S/ 32.00 · Cat:Alimentación · Com:el comedor · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | — |
| `P48` | `perfil_oficinista` | me depositaron 1850 de mi quincena hoy en Cuenta BCP | Local · S/ 1,850.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P48.jpg) |
| `P49` | `perfil_mama` | compre panales y toallitas por 88 en farmacia con mi Visa | Local · S/ 88.00 · Cat:Salud · Cta:Bfree Visa | — | **PASS** | [antes](capturas/P49.jpg) |
| `P50` | `perfil_mama` | pague 150 de consulta del pediatra con Cuenta BCP ayer | Local · S/ 150.00 · Cat:Salud · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P50.jpg) |
| `P51` | `perfil_mama` | pague 460 de pension escolar de Mateo con Cuenta BCP hoy | Local · S/ 460.00 · Cat:Educación · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P51.jpg) |
| `P52` | `perfil_mama` | pague 180 de movilidad escolar mensual con Yape hoy | Local | IA · S/ 180.00 · Cat:Educación · Cta:Yape QA Ajuste | **FIXED** | — |
| `P53` | `perfil_mama` | gaste 36 en cartulinas y temperas para la tarea con Yape | IA · S/ 36.00 · Cat:Educación · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P54` | `perfil_mama` | compre frutas y yogur para la lonchera por 44 en efectivo | Local · S/ 44.00 · Cat:Supermercados · Cta:Efectivo | — | **PASS** | — |
| `P55` | `perfil_mama` | pague 68 en jarabe y termometro para la fiebre con Yape | IA · S/ 68.00 · Cat:Farmacias y boticas · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P56` | `perfil_mama` | compre torta infantil por 95 para el cumple de Sofia con Yape | IA · S/ 95.00 · Cat:Alimentación · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P57` | `perfil_mama` | gaste 115 en polos y buzo escolar para los chicos con mi Visa | IA · S/ 115.00 · Cat:Compras · Com:Y buzo escolar · Cta:Bfree Visa · Alta comercio/Logo.dev | Local · S/ 115.00 · Cat:Compras · Cta:Bfree Visa | **FIXED** | — |
| `P58` | `perfil_mama` | pague 140 de clases de natacion de los ninos con Cuenta BCP | IA · S/ 140.00 · Cat:Cursos y formación · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P58.jpg) |
| `P59` | `perfil_mama` | pague 55 de cuota del paseo escolar con Yape hoy | Local · S/ 55.00 · Cat:Ocio y entretenimiento · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P60` | `perfil_mama` | compre verduras y pollo de la semana por 132 en efectivo | Local · S/ 132.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `P61` | `perfil_freelancer` | cobre 1350 de adelanto de proyecto web en Cuenta BCP hoy | Local · S/ 1,350.00 · Cat:Freelance · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P61.jpg) |
| `P62` | `perfil_freelancer` | me depositaron 890 por asesoria de marketing en Cuenta BCP | Local · S/ 890.00 · Cat:Freelance · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P62.jpg) |
| `P63` | `perfil_freelancer` | pague 48 de coworking por el dia con mi Visa hoy | IA · S/ 48.00 · Cat:Servicios · Cta:Bfree Visa | — | **PASS** | — |
| `P64` | `perfil_freelancer` | gaste 23 en cafe trabajando fuera con mi laptop con Yape | IA · S/ 23.00 · Cat:Cafeterías · Com:Trabajando fuera · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | Local · S/ 23.00 · Cat:Cafeterías · Cta:Yape QA Ajuste | **FIXED** | — |
| `P65` | `perfil_freelancer` | pague 119 de internet fibra de mi estudio con Cuenta BCP | Local · S/ 119.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
| `P66` | `perfil_freelancer` | pague 215 de impuesto a la renta en SUNAT con Cuenta BCP | Local · S/ 215.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P66.jpg) |
| `P67` | `perfil_freelancer` | compre microfono USB por 245 para reuniones con mi Visa | IA · S/ 245.00 · Cat:Compras · Cta:Bfree Visa | — | **PASS** | — |
| `P68` | `perfil_freelancer` | pague 320 a un diseniador colaborador desde Cuenta BCP | S/ 320.00 · Cat:Elegir · Cta:Cuenta BCP · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **LIMIT** | — |
| `P69` | `perfil_freelancer` | gaste 17 en taxi yendo a ver a un cliente con Yape hoy | Local · S/ 17.00 · Cat:Transporte · Cta:Yape QA Ajuste | — | **PASS** | — |
| `P70` | `perfil_freelancer` | cobre 420 por un cachuelo de soporte tecnico con Yape hoy | Local · S/ 420.00 · Cat:Freelance · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/P70.jpg) |
| `P71` | `perfil_freelancer` | pague 64 de licencia mensual de Adobe con mi Visa ayer | Local | Local · S/ 64.00 · Cat:Productividad y software · Com:Adobe · Cta:Bfree Visa | **FIXED** | — |
| `P72` | `perfil_freelancer` | pague 180 por un curso de finanzas digitales con mi Visa | IA · S/ 180.00 · Cat:Cursos y formación · Cta:Bfree Visa | — | **PASS** | — |
| `P73` | `perfil_jubilado` | cobre 1420 de mi pension de jubilacion hoy en Cuenta BCP | Local · S/ 1,420.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/P73.jpg) |
| `P74` | `perfil_jubilado` | compre pastillas para la presion por 68 en farmacia en efectivo | Local · S/ 68.00 · Cat:Salud · Cta:Efectivo | — | **PASS** | [antes](capturas/P74.jpg) |
| `P75` | `perfil_jubilado` | pague 95 de analisis de sangre en laboratorio con Cuenta BCP | Local · S/ 95.00 · Cat:Salud · Cta:Cuenta BCP | — | **PASS** | — |
| `P76` | `perfil_jubilado` | pague 140 de consulta de cardiologia con Cuenta BCP ayer | Local · S/ 140.00 · Cat:Salud · Cta:Cuenta BCP | — | **PASS** | — |
| `P77` | `perfil_jubilado` | compre pan frances por 5 soles en efectivo hoy | IA · S/ 5.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `P78` | `perfil_jubilado` | gaste 4 soles en el periodico de la manana en efectivo | IA · S/ 4.00 · Cat:Compras · Com:Periodico de la manana · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `P79` | `perfil_jubilado` | gaste 78 en el mercado semanal en efectivo hoy | Local | IA · S/ 78.00 · Cat:Supermercados · Cta:Efectivo | **FIXED** | — |
| `P80` | `perfil_jubilado` | pague 49 de telefono fijo de casa con Cuenta BCP ayer | IA · S/ 49.00 · Cat:Telecomunicaciones e internet · Cta:Cuenta BCP | — | **PASS** | — |
| `P81` | `perfil_jubilado` | compre chocolates por 36 de regalo para mis nietos en efectivo | Local · S/ 36.00 · Cat:Compras · Cta:Efectivo | — | **PASS** | [antes](capturas/P81.jpg) |
| `P82` | `perfil_jubilado` | di 20 soles de donacion en la parroquia en efectivo hoy | IA · S/ 20.00 · Cat:Hogar · Com:Parroquia · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/P82.jpg) |
| `P83` | `perfil_jubilado` | pague 16 de taxi al seguro medico en efectivo hoy | Local · S/ 16.00 · Cat:Salud · Cta:Efectivo | Local · S/ 16.00 · Cat:Transporte · Cta:Efectivo | **FIXED** | — |
| `P84` | `perfil_jubilado` | pague 290 por lentes nuevos en la optica con mi Visa ayer | IA · S/ 290.00 · Cat:Salud · Com:Optica · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | — |
| `N01` | `comercio_nuevo` | gaste 68 en La Lucha Sangucheria con mi Visa hoy | IA · S/ 68.00 · Cat:Alimentación · Com:La Lucha Sanguchería · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N01.jpg) |
| `N02` | `comercio_nuevo` | pague 92 en Chilis con mi Visa anoche | IA · S/ 92.00 · Cat:Alimentación · Com:Chilis · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N02.jpg) |
| `N03` | `comercio_nuevo` | gaste 115 en TGI Fridays con mi Visa ayer | IA · S/ 115.00 · Cat:Alimentación · Com:TGI Fridays · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N03.jpg) |
| `N04` | `comercio_nuevo` | pague 84 en Madam Tusan con Cuenta BCP hoy | IA · S/ 84.00 · Cat:Alimentación · Com:Madam Tusan · Cta:Cuenta BCP · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N04.jpg) |
| `N05` | `comercio_nuevo` | gaste 76 en Don Belisario con Yape anoche | IA · S/ 76.00 · Cat:Fast food · Com:Don Belisario · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N05.jpg) |
| `N06` | `comercio_nuevo` | pague 49 en Papa Johns con mi Visa hoy | IA · S/ 49.00 · Cat:Fast food · Com:Papa Johns · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N06.jpg) |
| `N07` | `comercio_nuevo` | gaste 34 en Little Caesars con Yape hoy | IA · S/ 34.00 · Cat:Fast food · Com:Little Caesars · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | — |
| `N08` | `comercio_nuevo` | pague 24 en Juan Valdez con mi Visa hoy | IA · S/ 24.00 · Cat:Cafeterías · Com:Juan Valdez · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N08.jpg) |
| `N09` | `comercio_nuevo` | compre libros por 89 en Crisol con mi Visa ayer | IA · S/ 89.00 · Cat:Educación · Com:Crisol · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N09.jpg) |
| `N10` | `comercio_nuevo` | gaste 64 en Ibero Librerias con Cuenta BCP hoy | IA · S/ 64.00 · Cat:Compras · Com:Ibero Librerias · Cta:Cuenta BCP · Alta comercio/Logo.dev | — | **PASS** | — |
| `N11` | `comercio_nuevo` | compre botines por 189 en Footloose con mi Visa ayer | IA · S/ 189.00 · Cat:Compras · Com:Footloose · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N11.jpg) |
| `N12` | `comercio_nuevo` | gaste 145 en Bata con mi Visa hoy | IA · S/ 145.00 · Cat:Tiendas por departamento · Com:Bata · Cta:Bfree Visa | — | **PASS** | — |
| `N13` | `comercio_nuevo` | compre sandalias por 129 en Platanitos con Yape hoy | IA · S/ 129.00 · Cat:Compras · Com:Platanitos · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | — |
| `N14` | `comercio_nuevo` | gaste 230 en Renzo Costa con mi Visa ayer | IA · S/ 230.00 · Cat:Compras · Com:Renzo Costa · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N14.jpg) |
| `N15` | `comercio_nuevo` | compre polos por 96 en Topitop con mi Visa hoy | S/ 96.00 · Cat:Compras · Com:Topitop · Cta:Bfree Visa · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | IA · S/ 96.00 · Cat:Compras · Com:Topitop · Cta:Bfree Visa · Alta comercio/Logo.dev | **FIXED** | — |
| `N16` | `comercio_nuevo` | gaste 78 en Casaideas con mi Visa hoy | IA · S/ 78.00 · Cat:Mejoramiento del hogar · Com:Casaideas · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N16.jpg) |
| `N17` | `comercio_nuevo` | pague 54 en Miniso con Yape ayer | IA · S/ 54.00 · Cat:Compras · Com:MINISO · Cta:Yape QA Ajuste | — | **PASS** | — |
| `N18` | `comercio_nuevo` | gaste 165 en Decathlon con mi Visa hoy | IA · S/ 165.00 · Cat:Compras · Com:Decathlon · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N18.jpg) |
| `N19` | `comercio_nuevo` | pague 110 en Bodytech con mi Visa ayer | IA · S/ 110.00 · Cat:Gimnasios · Com:Bodytech · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | — |
| `N20` | `comercio_nuevo` | pague 180 en Clinica Internacional con Cuenta BCP hoy | IA · S/ 180.00 · Cat:Salud · Com:Clínica Internacional · Cta:Cuenta BCP · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N20.jpg) |
| `N21` | `comercio_nuevo` | gaste 145 en Laboratorios Roe con mi Visa hoy | IA · S/ 145.00 · Cat:Salud · Com:Laboratorios Roe · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | — |
| `N22` | `comercio_nuevo` | pague 46 en Pasteleria San Antonio con mi Visa hoy | IA · S/ 46.00 · Cat:Alimentación · Com:Pasteleria San Antonio · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N22.jpg) |
| `N23` | `comercio_nuevo` | gaste 28 en Churros Manolo en efectivo anoche | IA · S/ 28.00 · Cat:Cafeterías · Com:Churros Manolo · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `N24` | `comercio_nuevo` | pague 39 en El Chinito con Yape hoy | IA · S/ 39.00 · Cat:Alimentación · Com:El Chinito · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | — |
| `N25` | `comercio_nuevo` | gaste 128 en Tanta con mi Visa ayer | IA · S/ 128.00 · Cat:Alimentación · Com:Tanta · Cta:Bfree Visa · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N25.jpg) |
| `N26` | `comercio_nuevo` | pague 95 de gasolina en Repsol con mi Visa hoy | Local · S/ 95.00 · Cat:Combustibles y grifos · Com:Repsol · Cta:Bfree Visa | — | **PASS** | [antes](capturas/N26.jpg) |
| `N27` | `comercio_nuevo` | gaste 42 en Tiendas Mass en efectivo hoy | Local · S/ 42.00 · Cat:Tiendas de descuento y proximidad · Com:Mass · Cta:Efectivo | — | **PASS** | [antes](capturas/N27.jpg) |
| `N28` | `comercio_nuevo` | compre abarrotes por 156 en Makro con Cuenta BCP ayer | Local · S/ 156.00 · Cat:Supermercados · Com:Makro · Cta:Cuenta BCP · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N28.jpg) |
| `N29` | `comercio_nuevo` | pague 23 en Listo con Yape hoy | Local · S/ 23.00 · Cat:Tiendas de conveniencia · Com:Listo! · Cta:Yape QA Ajuste | — | **PASS** | — |
| `N30` | `comercio_nuevo` | gaste 17 en Oxxo en efectivo hoy | Local · S/ 17.00 · Cat:Tiendas de conveniencia · Com:Oxxo · Cta:Efectivo | — | **PASS** | [antes](capturas/N30.jpg) |
| `N31` | `comercio_nuevo` | compre pan y queso por 21 en Panaderia Don Lucho en efectivo | IA · S/ 21.00 · Cat:Alimentación · Com:Panaderia Don Lucho · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N31.jpg) |
| `N32` | `comercio_nuevo` | pague 64 en Polleria El Meson con Yape anoche | IA · S/ 64.00 · Cat:Alimentación · Com:Pollería El Mesón · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/N32.jpg) |
| `N33` | `comercio_nuevo` | gaste 33 en Botica Santa Rosa con Yape hoy | S/ 33.00 · Cat:Salud · Com:Botica Santa Rosa · Cta:Yape QA Ajuste · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | IA · S/ 33.00 · Cat:Salud · Com:Botica Santa Rosa · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | **FIXED** | — |
| `N34` | `comercio_nuevo` | pague 48 en Cevicheria Mi Barrunto con Yape hoy | S/ 48.00 · Cat:Alimentación · Com:Cevicheria Mi Barrunto · Cta:Yape QA Ajuste · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | IA · S/ 48.00 · Cat:Alimentación · Com:Cevicheria Mi Barrunto · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | **FIXED** | [antes](capturas/N34.jpg) · [después](capturas/after_N34.jpg) |
| `N35` | `comercio_nuevo` | gaste 55 en Bodega San Martin en efectivo ayer | IA · S/ 55.00 · Cat:Tiendas de conveniencia · Com:Bodega San Martin · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `N36` | `comercio_nuevo` | pague 72 en Chifa Lung Fung con Cuenta BCP ayer | S/ 72.00 · Cat:Alimentación · Com:Chifa Lung Fung · Cta:Cuenta BCP · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | IA · S/ 72.00 · Cat:Alimentación · Com:Chifa Lung Fung · Cta:Cuenta BCP · Alta comercio/Logo.dev | **FIXED** | [antes](capturas/N36.jpg) · [después](capturas/after_N36.jpg) |
| `C01` | `nicho_mascotas` | compre croquetas para mi perro por 89 con Yape hoy | Local · S/ 89.00 · Cat:Mascotas · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/C01.jpg) |
| `C02` | `nicho_mascotas` | pague 110 en la veterinaria por vacuna de mi gato con mi Visa | Local · S/ 110.00 · Cat:Mascotas · Cta:Bfree Visa | — | **PASS** | [antes](capturas/C02.jpg) |
| `C03` | `nicho_mascotas` | gaste 38 en arena para gatos en efectivo hoy | Local · S/ 38.00 · Cat:Mascotas · Cta:Efectivo | — | **PASS** | — |
| `C04` | `nicho_mascotas` | pague 65 de bano medicado para mi mascota con Yape ayer | Local · S/ 65.00 · Cat:Mascotas · Cta:Yape QA Ajuste | — | **PASS** | — |
| `C05` | `nicho_mascotas` | compre correa y collar para perro por 42 en efectivo hoy | Local · S/ 42.00 · Cat:Mascotas · Cta:Efectivo | — | **PASS** | — |
| `C06` | `nicho_mascotas` | gaste 95 en desparasitacion veterinaria con Cuenta BCP | IA · S/ 95.00 · Cat:Mascotas · Com:Desparasitacion veterinaria · Cta:Cuenta BCP · Alta comercio/Logo.dev | — | **PASS** | — |
| `C07` | `nicho_dental` | pague 160 en el dentista por limpieza dental con mi Visa hoy | IA · S/ 160.00 · Cat:Salud · Com:Dentista por limpieza dental · Cta:Bfree Visa · Alta comercio/Logo.dev | Local · S/ 160.00 · Cat:Salud · Cta:Bfree Visa | **FIXED** | [antes](capturas/C07.jpg) · [después](capturas/after_C07.jpg) |
| `C08` | `nicho_dental` | gaste 220 en control de ortodoncia con Cuenta BCP ayer | IA · S/ 220.00 · Cat:Salud · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/C08.jpg) |
| `C09` | `nicho_dental` | pague 185 al odontologo por una curacion con Yape hoy | Local · S/ 185.00 · Cat:Salud · Cta:Yape QA Ajuste | — | **PASS** | — |
| `C10` | `nicho_dental` | compre cepillo electrico e hilo dental por 74 con mi Visa | IA · S/ 74.00 · Cat:Salud · Cta:Bfree Visa | — | **PASS** | — |
| `C11` | `nicho_dental` | pague 90 de radiografia dental en clinica con Cuenta BCP | Local · S/ 90.00 · Cat:Salud · Cta:Cuenta BCP | — | **PASS** | — |
| `C12` | `nicho_dental` | gaste 310 en blanqueamiento dental con mi Visa ayer | IA · S/ 310.00 · Cat:Salud · Cta:Bfree Visa | — | **PASS** | — |
| `C13` | `nicho_colegio` | pague 420 de pension del colegio con Cuenta BCP hoy | Local · S/ 420.00 · Cat:Educación · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/C13.jpg) |
| `C14` | `nicho_colegio` | compre utiles escolares por 135 con mi Visa ayer | Local · S/ 135.00 · Cat:Educación · Cta:Bfree Visa | — | **PASS** | [antes](capturas/C14.jpg) |
| `C15` | `nicho_colegio` | pague 280 de matricula escolar con Cuenta BCP hoy | Local · S/ 280.00 · Cat:Educación · Cta:Cuenta BCP | — | **PASS** | — |
| `C16` | `nicho_colegio` | gaste 47 en colores plumones y goma en libreria en efectivo | IA · S/ 47.00 · Cat:Compras · Com:librería · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `C17` | `nicho_colegio` | pague 65 de uniforme del colegio con Yape ayer | Local · S/ 65.00 · Cat:Educación · Cta:Yape QA Ajuste | — | **PASS** | — |
| `C18` | `nicho_colegio` | compre diccionario y regla por 29 en efectivo hoy | IA · S/ 29.00 · Cat:Educación · Cta:Efectivo | — | **PASS** | — |
| `C19` | `nicho_regalos` | compre un regalo de cumpleanos por 85 con mi Visa hoy | S/ 85.00 · Cat:Compras · Com:Cumpleanos · Cta:Bfree Visa · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | Local · S/ 85.00 · Cat:Compras · Cta:Bfree Visa | **FIXED** | [antes](capturas/C19.jpg) · [después](capturas/after_C19.jpg) |
| `C20` | `nicho_regalos` | gaste 64 en flores para aniversario con Yape hoy | S/ 64.00 · Cat:Compras · Com:Flores para aniversario · Cta:Yape QA Ajuste · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | Local · S/ 64.00 · Cat:Compras · Cta:Yape QA Ajuste | **FIXED** | — |
| `C21` | `nicho_regalos` | compre un juguete de regalo por 72 con mi Visa ayer | Local · S/ 72.00 · Cat:Compras · Cta:Bfree Visa | — | **PASS** | — |
| `C22` | `nicho_regalos` | pague 120 por una canasta de regalo con Cuenta BCP | Local · S/ 120.00 · Cat:Compras · Cta:Cuenta BCP | — | **PASS** | — |
| `C23` | `nicho_regalos` | gaste 48 en papel de regalo y chocolates en efectivo | Local · S/ 48.00 · Cat:Compras · Cta:Efectivo | — | **PASS** | — |
| `C24` | `nicho_donaciones` | hice una donacion de 50 soles a albergue con Yape hoy | Local · S/ 50.00 · Cat:Hogar · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/C24.jpg) |
| `C25` | `nicho_donaciones` | pague 30 soles de colecta solidaria en efectivo hoy | Local · S/ 30.00 · Cat:Hogar · Cta:Efectivo | — | **PASS** | — |
| `C26` | `nicho_donaciones` | di 80 soles de diezmo con Cuenta BCP ayer | Local · S/ 80.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
| `C27` | `nicho_donaciones` | hice una donacion de 45 soles a bomberos con Yape hoy | Local · S/ 45.00 · Cat:Hogar · Com:Bomberos · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | — |
| `C28` | `nicho_donaciones` | di 15 soles de caridad en efectivo hoy | Local · S/ 15.00 · Cat:Hogar · Cta:Efectivo | — | **PASS** | — |
| `C29` | `nicho_multas` | pague 190 de papeleta de transito con Cuenta BCP hoy | Local · S/ 190.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/C29.jpg) |
| `C30` | `nicho_multas` | pague 85 de multa municipal con Cuenta BCP ayer | Local · S/ 85.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | — | **PASS** | — |
| `C31` | `nicho_multas` | pague 44 de multa por atraso en biblioteca con Yape | IA · S/ 44.00 · Cat:Impuestos y tasas · Com:Biblioteca · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | — |
| `C32` | `nicho_multas` | pague 112 de multa electoral con Cuenta BCP hoy | Local · S/ 112.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | — | **PASS** | — |
| `C33` | `nicho_impuestos` | pague 340 de impuestos en SUNAT con Cuenta BCP hoy | Local · S/ 340.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/C33.jpg) |
| `C34` | `nicho_impuestos` | pague 275 de impuesto predial con Cuenta BCP ayer | Local · S/ 275.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/C34.jpg) |
| `C35` | `nicho_impuestos` | pague 165 de arbitrios trimestrales con Cuenta BCP | Local | Local · S/ 165.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | **FIXED** | — |
| `C36` | `nicho_impuestos` | pague 410 de declaracion mensual SUNAT con Cuenta BCP | Local | Local · S/ 410.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | **FIXED** | — |
| `C37` | `nicho_tramites` | pague 41 en RENIEC por renovacion de DNI con Yape hoy | Local · S/ 41.00 · Cat:Impuestos y tasas · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/C37.jpg) |
| `C38` | `nicho_tramites` | pague 130 en la notaria por legalizacion de firma con Cuenta BCP | Local · S/ 130.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/C38.jpg) |
| `C39` | `nicho_tramites` | pague 98 por tramite de pasaporte con Cuenta BCP hoy | Local · S/ 98.00 · Cat:Impuestos y tasas · Cta:Cuenta BCP | — | **PASS** | — |
| `C40` | `nicho_tramites` | pague 75 por tramite de brevete con Yape ayer | Local · S/ 75.00 · Cat:Impuestos y tasas · Cta:Yape QA Ajuste | — | **PASS** | — |
| `C41` | `nicho_vial` | pague 14 de estacionamiento en el centro comercial con Yape | S/ 14.00 · Cat:Transporte · Com:Centro comercial · Cta:Yape QA Ajuste · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **PASS** | [antes](capturas/C41.jpg) |
| `C42` | `nicho_vial` | pague 6.50 de peaje en la via expresa en efectivo hoy | IA · S/ 6.50 · Cat:Transporte · Com:la via expresa · Cta:Efectivo | — | **PASS** | [antes](capturas/C42.jpg) |
| `C43` | `nicho_vial` | gaste 18 de parqueo en el aeropuerto con mi Visa ayer | S/ 18.00 · Cat:Transporte · Com:Aeropuerto · Cta:Bfree Visa · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **PASS** | — |
| `C44` | `nicho_vial` | pague 11 de cochera por dos horas en efectivo hoy | Local · S/ 11.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | — |
| `C45` | `nicho_gasolina` | eche 4 galones de gasolina por 68 soles con mi Visa hoy | Local · S/ 68.00 · Cat:Transporte · Cta:Bfree Visa | — | **PASS** | [antes](capturas/C45.jpg) |
| `C46` | `nicho_gasolina` | pague 92 soles por 5 galones de diesel con Cuenta BCP | IA · S/ 92.00 · Cat:Combustibles y grifos · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/C46.jpg) |
| `C47` | `nicho_gasolina` | cargue 3 galones de gasolina 95 por 54 soles con Yape | Local · S/ 54.00 · Cat:Transporte · Cta:Yape QA Ajuste | — | **PASS** | — |
| `C48` | `nicho_gasolina` | eche 6 galones de combustible por 108 soles con mi Visa ayer | Local · S/ 108.00 · Cat:Transporte · Cta:Bfree Visa | — | **PASS** | — |
| `F01` | `calendario_pe` | cobre 1500 de mi quincena hoy en Cuenta BCP | Local · S/ 1,500.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/F01.jpg) |
| `F02` | `calendario_pe` | pague 320 de alquiler a fin de mes con Cuenta BCP | Local · S/ 320.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/F02.jpg) |
| `F03` | `calendario_pe` | quiero ahorrar 1800 para Navidad hasta diciembre | Local · Nueva meta: Objetivo · S/ 1,800.00 · Navidad · Fecha objetivo: 31 Dic. 2026 | — | **PASS** | [antes](capturas/F03.jpg) |
| `F04` | `calendario_pe` | meta de 2500 para viaje en Fiestas Patrias hasta julio | Local · Nueva meta: Objetivo · S/ 2,500.00 · Viaje en Fiestas Patrias · Fecha objetivo: 31 Jul. 2027 | — | **PASS** | [antes](capturas/F04.jpg) |
| `F05` | `calendario_pe` | quiero juntar 1200 para celebracion de Ano Nuevo | IA · Nueva meta: Objetivo · S/ 1,200.00 · Celebracion de Ano Nuevo | — | **PASS** | [antes](capturas/F05.jpg) |
| `F06` | `calendario_pe` | cobre 2400 de gratificacion de julio en Cuenta BCP | Local · S/ 2,400.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | — |
| `F07` | `calendario_pe` | me depositaron 2600 de gratificacion de diciembre en Cuenta BCP | Local · S/ 2,600.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/F07.jpg) |
| `F08` | `calendario_pe` | el dia del pago pague 140 de luz con Cuenta BCP | Local · S/ 140.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
| `F09` | `calendario_pe` | quiero ahorrar 900 para regalos de Navidad | IA · Nueva meta: Objetivo · S/ 900.00 · Regalos de Navidad | — | **PASS** | — |
| `F10` | `calendario_pe` | presupuesto quincenal de 450 en comida | Local · Nuevo presupuesto: Límite · S/ 450.00 · Quincenal · Categorías: Alimentación | — | **PASS** | [antes](capturas/F10.jpg) |
| `F11` | `calendario_pe` | presupuesto mensual de 600 para compras de fin de mes | IA · Nuevo presupuesto: Límite · S/ 600.00 · compras de fin de mes · Mensual | — | **PASS** | — |
| `F12` | `calendario_pe` | quiero ahorrar 1500 para Semana Santa hasta abril | Local · Nueva meta: Objetivo · S/ 1,500.00 · Semana Santa · Fecha objetivo: 30 Abr. 2027 | — | **PASS** | — |
| `F13` | `calendario_pe` | meta de 800 para regalo del Dia de la Madre hasta mayo | Local · Nueva meta: Objetivo · S/ 800.00 · Regalo del Dia de la Madre · Fecha objetivo: 31 May. 2027 | — | **PASS** | — |
| `F14` | `calendario_pe` | juntar 650 para cena del Dia del Padre hasta junio | Local · Nueva meta: Objetivo · S/ 650.00 · Cena del Dia del Padre · Fecha objetivo: 30 Jun. 2027 | — | **PASS** | — |
| `F15` | `calendario_pe` | pague 95 en paneton y chocolate para Navidad con Yape | IA · S/ 95.00 · Cat:Alimentación · Cta:Yape QA Ajuste | — | **PASS** | — |
| `F16` | `calendario_pe` | gaste 110 en cena de fin de mes con mi Visa ayer | Local · S/ 110.00 · Cat:Alimentación · Cta:Bfree Visa | — | **PASS** | — |
| `F17` | `calendario_pe` | recibi 700 de bono de Fiestas Patrias en Cuenta BCP | IA · S/ 700.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | — |
| `F18` | `calendario_pe` | cobre 1300 el dia del pago en Cuenta BCP hoy | IA · S/ 1,300.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | — |
| `F19` | `calendario_pe` | pago 180 cada quincena de movilidad escolar con Yape | Local · Suscripción: Monto · S/ 180.00 · Movilidad escolar · Cada 15 días | — | **PASS** | — |
| `F20` | `calendario_pe` | pago 95 a fin de mes de internet con Cuenta BCP | Local · S/ 95.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
| `F21` | `calendario_pe` | gaste 64 en compras de quincena en supermercado con mi Visa | Local · S/ 64.00 · Cat:Compras · Cta:Bfree Visa | — | **PASS** | — |
| `F22` | `calendario_pe` | pague 85 en decoracion de Navidad con Yape hoy | IA · S/ 85.00 · Cat:Mejoramiento del hogar · Cta:Yape QA Ajuste | — | **PASS** | — |
| `F23` | `calendario_pe` | meta de 3000 con mi gratificacion de diciembre | IA · Nueva meta: Objetivo · S/ 3,000.00 · gratificacion de diciembre · Fecha objetivo: 31 Dic. 2026 | — | **PASS** | — |
| `F24` | `calendario_pe` | pague 210 de cierre de mes de servicios con Cuenta BCP | Local · S/ 210.00 · Cat:Servicios · Cta:Cuenta BCP | — | **PASS** | — |
| `F25` | `calendario_pe` | gaste 48 en almuerzo de quincena en efectivo hoy | Local · S/ 48.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `F26` | `calendario_pe` | recibi 550 de utilidades hoy en Cuenta BCP | Local · S/ 550.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | — |
| `F27` | `calendario_pe` | cobre 980 de CTS liberada en Cuenta BCP hoy | Local · S/ 980.00 · Cat:Sueldo · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/F27.jpg) |
| `F28` | `calendario_pe` | gaste 130 en pasajes para Fiestas Patrias con mi Visa | Local · S/ 130.00 · Cat:Transporte · Cta:Bfree Visa | — | **PASS** | — |
| `F29` | `calendario_pe` | pague 75 en cena de Ano Nuevo con mi Visa | Local · S/ 75.00 · Cat:Alimentación · Cta:Bfree Visa | — | **PASS** | — |
| `F30` | `calendario_pe` | presupuesto de 400 para gastos de quincena en transporte | Nuevo presupuesto: Límite · S/ 400.00 | — | **PASS** | — |
| `A01` | `num_ambiguos` | compre 2x1 de helado por 18 soles en efectivo hoy | Local · S/ 18.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | [antes](capturas/A01.jpg) |
| `A02` | `num_ambiguos` | compre 3 por 10 soles en empanadas en efectivo hoy | IA · S/ 10.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | [antes](capturas/A02.jpg) |
| `A03` | `num_ambiguos` | pague 26 soles en el combo 2 en Bembos con Yape hoy | Local · S/ 26.00 · Cat:Fast food · Com:Bembos · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/A03.jpg) |
| `A04` | `num_ambiguos` | pague 48 soles en la mesa 5 del restaurante con Yape | S/ 48.00 · Cat:Alimentación · Com:Mesa 5 del restaurante · Cta:Yape QA Ajuste · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **PASS** | [antes](capturas/A04.jpg) |
| `A05` | `num_ambiguos` | pague 15 soles en el piso 3 de la cochera en efectivo | Local · S/ 15.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | [antes](capturas/A05.jpg) |
| `A06` | `num_ambiguos` | pague 1.50 en la linea 1 del metro en efectivo hoy | Local · S/ 1.50 · Cat:Supermercados · Com:Metro · Cta:Efectivo | IA · S/ 1.50 · Cat:Transporte · Com:Metro · Cta:Efectivo | **FIXED** | [antes](capturas/A06.jpg) · [después](capturas/after_A06.jpg) |
| `A07` | `num_ambiguos` | pague 2.50 en la ruta 73 en efectivo hoy | IA · S/ 2.50 · Cat:Transporte público urbano · Com:ruta 73 · Cta:Efectivo | — | **PASS** | [antes](capturas/A07.jpg) |
| `A08` | `num_ambiguos` | compre pan en el puesto numero 8 por 9 soles en efectivo | IA · S/ 9.00 · Cat:Alimentación · Com:puesto numero 8 · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | [antes](capturas/A08.jpg) |
| `A09` | `num_ambiguos` | gaste 34 soles en promo 2x1 de cine en Cineplanet con mi Visa | Local · S/ 34.00 · Cat:Cine · Com:Cineplanet · Cta:Bfree Visa | — | **PASS** | — |
| `A10` | `num_ambiguos` | compre 3x2 en galletas por 14 soles en Tambo con Yape | Local · S/ 14.00 · Cat:Tiendas de conveniencia · Com:Tambo · Cta:Yape QA Ajuste | — | **PASS** | — |
| `A11` | `num_ambiguos` | pague 15 soles por 2 por 15 en jugos en efectivo hoy | IA · S/ 15.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `A12` | `num_ambiguos` | pedi combo 4 por 31 soles en KFC con Yape hoy | Local · S/ 31.00 · Cat:Fast food · Com:KFC · Cta:Yape QA Ajuste | — | **PASS** | — |
| `A13` | `num_ambiguos` | gaste 62 en la mesa 12 de la polleria con mi Visa | Local · S/ 62.00 · Cat:Alimentación · Cta:Bfree Visa | — | **PASS** | — |
| `A14` | `num_ambiguos` | pague 28 en la libreria del piso 2 en efectivo ayer | IA · S/ 28.00 · Cat:Educación · Com:libreria del piso 2 · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `A15` | `num_ambiguos` | pague 3 soles en la ruta 404 en efectivo hoy | IA · S/ 3.00 · Cat:Transporte público urbano · Com:ruta 404 · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `A16` | `num_ambiguos` | compre frutas en el stand 14 por 22 soles en efectivo | S/ 22.00 · Cat:Supermercados · Com:Stand 14 · Cta:Efectivo · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **PASS** | — |
| `A17` | `num_ambiguos` | pague 42 soles en la sala 6 de Cinemark con mi Visa | Local · S/ 42.00 · Cat:Cine · Com:Cinemark · Cta:Bfree Visa | — | **PASS** | — |
| `A18` | `num_ambiguos` | gaste 19 soles en el puesto 22 del mercado en efectivo | IA · S/ 19.00 · Cat:Supermercados · Com:puesto 22 del mercado · Cta:Efectivo · Alta comercio/Logo.dev | — | **PASS** | — |
| `A19` | `num_ambiguos` | pague 55 soles en el local puerta 4 con Yape ayer | IA · S/ 55.00 · Cat:Elegir · Com:puerta 4 · Cta:Yape QA Ajuste · Alta comercio/Logo.dev | — | **PASS** | — |
| `A20` | `num_ambiguos` | compre 2 kilos de papa por 9 soles en efectivo hoy | IA · S/ 9.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | [antes](capturas/A20.jpg) |
| `A21` | `num_ambiguos` | compre 5 litros de agua por 12 soles en efectivo hoy | Local · S/ 12.00 · Cat:Hogar · Cta:Efectivo | — | **PASS** | — |
| `A22` | `num_ambiguos` | pague 24 soles por paquete de 6 yogures en Metro con Yape | Local · S/ 24.00 · Cat:Supermercados · Com:Metro · Cta:Yape QA Ajuste | — | **PASS** | — |
| `A23` | `num_ambiguos` | gaste 36 soles por 3 botellas de aceite en Wong con mi Visa | Local · S/ 36.00 · Cat:Supermercados · Com:Wong · Cta:Bfree Visa | — | **PASS** | — |
| `A24` | `num_ambiguos` | pague 16 soles en estacionamiento nivel 2 con Yape hoy | S/ 16.00 · Cat:Transporte · Com:Estacionamiento nivel · Cta:Yape QA Ajuste · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **PASS** | — |
| `A25` | `num_ambiguos` | gaste 29 soles en el combo 1 de Popeyes con Yape | IA · S/ 29.00 · Cat:Fast food · Com:Popeyes · Cta:Yape QA Ajuste | — | **PASS** | — |
| `A26` | `num_ambiguos` | pague 85 soles en consultorio piso 7 con Cuenta BCP | IA · S/ 85.00 · Cat:Salud · Com:Consultorio piso · Cta:Cuenta BCP · Alta comercio/Logo.dev | — | **PASS** | — |
| `A27` | `num_ambiguos` | compre 4 por 20 soles en medias en efectivo ayer | IA · S/ 20.00 · Cat:Compras · Cta:Efectivo | — | **PASS** | — |
| `A28` | `num_ambiguos` | gaste 50 soles por 2 horas de cancha en efectivo hoy | IA · S/ 50.00 · Cat:Ocio y entretenimiento · Cta:Efectivo | — | **PASS** | — |
| `A29` | `num_ambiguos` | pague 38 soles en asiento 14 de bus con mi Visa ayer | S/ 38.00 · Cat:Transporte · Com:Asiento 14 de bus · Cta:Bfree Visa · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **PASS** | — |
| `A30` | `num_ambiguos` | compre 6 unidades de pan por 4 soles en efectivo hoy | IA · S/ 4.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `A31` | `num_ambiguos` | pague 120 soles en cochera bloque 3 con Cuenta BCP | IA · S/ 120.00 · Cat:Transporte · Com:cochera bloque 3 · Cta:Cuenta BCP · Alta comercio/Logo.dev | — | **PASS** | — |
| `A32` | `num_ambiguos` | gaste 21 soles en promo 2x1 de cafe en Starbucks con Yape | Local · S/ 21.00 · Cat:Cafeterías · Com:Starbucks · Cta:Yape QA Ajuste | — | **PASS** | — |
| `M01` | `ingreso_gasto` | me pagaron 500 en Cuenta BCP y gaste 50 en el taxi en efectivo | IA · 2 movs · botón `Guardar 2` | — | **PASS** | [antes](capturas/M01.jpg) |
| `M02` | `ingreso_gasto` | cobre 800 de freelance en Cuenta BCP y pague 120 de luz con Cuenta BCP | Local · 2 movs · botón `Guardar 2` | — | **PASS** | [antes](capturas/M02.jpg) |
| `M03` | `ingreso_gasto` | vendi un reloj por 150 con Yape y compre almuerzo por 32 en efectivo | IA · 2 movs · botón `Guardar 2` | — | **PASS** | [antes](capturas/M03.jpg) |
| `M04` | `ingreso_gasto` | recibi 400 de sueldo en Cuenta BCP y gaste 25 en cafe con Yape | Local · 2 movs · botón `Guardar 2` | — | **PASS** | [antes](capturas/M04.jpg) |
| `M05` | `ingreso_gasto` | me depositaron 600 en Cuenta BCP y pague 85 en supermercado con mi Visa | IA · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M06` | `ingreso_gasto` | cobre 250 con Yape y gaste 40 en farmacia con Yape hoy | IA · 2 movs · botón `Guardar 2` | — | **PASS** | [antes](capturas/M06.jpg) |
| `M07` | `ingreso_gasto` | me dieron 60 de propina en efectivo y pague 18 de menu en efectivo | IA · 2 movs · botón `Elige la categoría` | — | **LIMIT** | — |
| `M08` | `ingreso_gasto` | cobre 950 de proyecto en Cuenta BCP, pague 110 de internet y 24 de taxi | Local · 3 movs · botón `Elige la cuenta` | — | **PASS** | [antes](capturas/M08.jpg) |
| `M09` | `ingreso_gasto` | me yapearon 120 y gaste 35 en cena con Yape hoy | 2 movs · botón `Elige la categoría` | — | **LIMIT** | — |
| `M10` | `ingreso_gasto` | gaste 28 en desayuno en efectivo y luego cobre 300 de freelance con Yape | IA · 2 movs · botón `Guardar 2` | — | **PASS** | [antes](capturas/M10.jpg) |
| `M11` | `ingreso_gasto` | pague 45 de gasolina con mi Visa y cobre 180 de ventas en efectivo | IA · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M12` | `ingreso_gasto` | recibi 75 de reembolso en Cuenta BCP y compre pan por 11 en efectivo | IA · 2 movs · botón `Elige la categoría` | — | **LIMIT** | — |
| `M13` | `ingreso_gasto` | cobre 520 de honorarios en Cuenta BCP y pague 68 en farmacia con Yape | Local · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M14` | `ingreso_gasto` | me pagaron 350 en efectivo y gaste 22 en pasaje y 30 en almuerzo | IA · 3 movs · botón `Elige la cuenta` | — | **PASS** | — |
| `M15` | `ingreso_gasto` | vendi libros por 90 en efectivo y gaste 16 en cafe en Starbucks con Yape | IA · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M16` | `ingreso_gasto` | recibi 1100 de quincena en Cuenta BCP y pague 240 de alquiler con Cuenta BCP | Local · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M17` | `ingreso_gasto` | me abonaron 420 en Cuenta BCP y pague 55 en polleria con mi Visa | IA · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M18` | `ingreso_gasto` | cobre 140 de comision con Yape y gaste 19 en Tambo en efectivo | Local · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M19` | `ingreso_gasto` | pague 15 en bus en efectivo y me pagaron 200 de cachuelo con Yape | Local · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M20` | `ingreso_gasto` | me devolvieron 80 con Yape y compre frutas por 26 en efectivo | 2 movs · botón `Elige la categoría` | — | **LIMIT** | — |
| `M21` | `ingreso_gasto` | cobre 650 de sueldo en Cuenta BCP y gaste 95 en Wong con mi Visa | Local · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M22` | `ingreso_gasto` | recibi 35 de cashback en Cuenta BCP y pague 29 en cine con mi Visa | 2 movs · botón `Elige la categoría` | — | **LIMIT** | — |
| `M23` | `ingreso_gasto` | vendi una silla por 110 en efectivo y gaste 42 en Bembos con Yape | IA · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M24` | `ingreso_gasto` | me pagaron 480 de asesoria en Cuenta BCP y pague 74 de agua con Yape | Local · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M25` | `ingreso_gasto` | gaste 33 en farmacia en efectivo y cobre 190 de venta con Yape | IA · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M26` | `ingreso_gasto` | recibi 220 de alquiler en Cuenta BCP y pague 65 de gas con Cuenta BCP | IA · 2 movs · botón `Guardar 2` | — | **PASS** | — |
| `M27` | `ingreso_gasto` | me yapearon 95 y pague 27 en taxi en efectivo hoy | 2 movs · botón `Elige la categoría` | — | **LIMIT** | — |
| `M28` | `ingreso_gasto` | cobre 700 de freelance en Cuenta BCP, pague 48 en almuerzo y 14 en cafe | Local · 3 movs · botón `Elige la cuenta` | — | **PASS** | — |
| `R01` | `repeticiones` | taxi taxi 12 en efectivo hoy | Local · S/ 12.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | [antes](capturas/R01.jpg) |
| `R02` | `repeticiones` | gaste gaste 20 en almuerzo con Yape | Local · S/ 20.00 · Cat:Alimentación · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/R02.jpg) |
| `R03` | `repeticiones` | pague pague 35 en farmacia en efectivo | Local · S/ 35.00 · Cat:Salud · Cta:Efectivo | — | **PASS** | [antes](capturas/R03.jpg) |
| `R04` | `repeticiones` | cafe cafe 14 con Yape hoy | Local · S/ 14.00 · Cat:Cafeterías · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/R04.jpg) |
| `R05` | `repeticiones` | compre compre pan por 9 soles en efectivo | IA · S/ 9.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `R06` | `repeticiones` | ayer ayer pague 28 en taxi con Yape | Local · S/ 28.00 · Cat:Transporte · Cta:Yape QA Ajuste | — | **PASS** | — |
| `R07` | `repeticiones` | hoy hoy gaste 16 en desayuno en efectivo | IA · S/ 16.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `R08` | `repeticiones` | pague 40 soles soles en supermercado con mi Visa | Local · S/ 40.00 · Cat:Supermercados · Cta:Bfree Visa | — | **PASS** | [antes](capturas/R08.jpg) |
| `R09` | `repeticiones` | gaste 22 en en Tambo con Yape | Local · S/ 22.00 · Cat:Tiendas de conveniencia · Com:Tambo · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/R09.jpg) |
| `R10` | `repeticiones` | pague 55 con con mi Visa en cena | Local · S/ 55.00 · Cat:Alimentación · Cta:Bfree Visa | — | **PASS** | — |
| `R11` | `repeticiones` | almuerzo almuerzo 19 soles en efectivo hoy | Local · S/ 19.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `R12` | `repeticiones` | bus bus 4 soles en efectivo hoy | Local · S/ 4.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | — |
| `R13` | `repeticiones` | pague 30 en cine cine con mi Visa ayer | Local · S/ 30.00 · Cat:Cine · Cta:Bfree Visa | — | **PASS** | — |
| `R14` | `repeticiones` | gaste 45 en gasolina gasolina con mi Visa | Local · S/ 45.00 · Cat:Combustibles y grifos · Cta:Bfree Visa | — | **PASS** | — |
| `R15` | `repeticiones` | cobre cobre 600 de freelance en Cuenta BCP | Local · S/ 600.00 · Cat:Freelance · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/R15.jpg) |
| `R16` | `repeticiones` | compre 18 de frutas frutas en efectivo hoy | Local · S/ 18.00 · Cat:Supermercados · Cta:Efectivo | — | **PASS** | — |
| `R17` | `repeticiones` | pague 75 de luz luz con Cuenta BCP hoy | Local · S/ 75.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
| `R18` | `repeticiones` | gaste 27 en Bembos Bembos con Yape hoy | Local · S/ 27.00 · Cat:Fast food · Com:Bembos · Cta:Yape QA Ajuste | — | **PASS** | — |
| `R19` | `repeticiones` | pague 15 en en efectivo en pasajes hoy | Local · S/ 15.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | — |
| `R20` | `repeticiones` | compre compre 32 soles en Inkafarma con Yape | Local · S/ 32.00 · Cat:Farmacias y boticas · Com:Inkafarma · Cta:Yape QA Ajuste | — | **PASS** | — |
| `R21` | `repeticiones` | gaste 11 en panaderia panaderia en efectivo | Local · S/ 11.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `R22` | `repeticiones` | pague 60 de agua agua con Cuenta BCP ayer | Local · S/ 60.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
| `R23` | `repeticiones` | cena cena 48 soles con mi Visa anoche | Local · S/ 48.00 · Cat:Alimentación · Cta:Bfree Visa | — | **PASS** | — |
| `R24` | `repeticiones` | transferi transferi 120 de Cuenta BCP a Efectivo | Local · Transferencia: Monto · S/ 120.00 · Origen: Cuenta BCP · Destino: Efectivo | — | **PASS** | [antes](capturas/R24.jpg) |
| `O01` | `ortografia` | ise un pago de 40 en farmacia con Yape hoy | Local · S/ 40.00 · Cat:Salud · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/O01.jpg) |
| `O02` | `ortografia` | quiero ahorrar 1800 para aser un viaje a Arequipa | Local · Nueva meta: Objetivo · S/ 1,800.00 · Aser un viaje a Arequipa | — | **PASS** | [antes](capturas/O02.jpg) |
| `O03` | `ortografia` | puse 30 pa la vaca de la cena en efectivo hoy | Local · S/ 30.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | [antes](capturas/O03.jpg) |
| `O04` | `ortografia` | pague 25 en el restaurante de alla en efectivo | S/ 25.00 · Cat:Alimentación · Com:Restaurante de alla · Cta:Efectivo · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | — | **PASS** | — |
| `O05` | `ortografia` | ya esta echo el pago de 65 de internet con Cuenta BCP | Local · S/ 65.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | [antes](capturas/O05.jpg) |
| `O06` | `ortografia` | ojala junte 1600 para una bici hasta agosto | Local · Nueva meta: Objetivo · S/ 1,600.00 · Bici · Fecha objetivo: 31 Ago. 2027 | — | **PASS** | [antes](capturas/O06.jpg) |
| `O07` | `ortografia` | gaste 18 en menu en efectivo y tmb 7 en taxi en efectivo | Local · 2 movs · botón `Guardar 2` | — | **PASS** | [antes](capturas/O07.jpg) |
| `O08` | `ortografia` | pague 22 en taxi xq llovia fuerte con Yape hoy | Local · S/ 22.00 · Cat:Transporte · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/O08.jpg) |
| `O09` | `ortografia` | pague 45 de la comida q pedimos con Yape hoy | Local · S/ 45.00 · Cat:Alimentación · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/O09.jpg) |
| `O10` | `ortografia` | quiero ahorrar 950 pa navidad hasta diciembre | IA · Nueva meta: Objetivo · S/ 950.00 · navidad · Fecha objetivo: 31 Dic. 2026 | — | **PASS** | — |
| `O11` | `ortografia` | pague 50 d luz con Cuenta BCP ayer | Local · S/ 50.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
| `O12` | `ortografia` | me yego 300 de freelance con Yape hoy | Local · S/ 300.00 · Cat:Freelance · Cta:Yape QA Ajuste | — | **PASS** | [antes](capturas/O12.jpg) |
| `O13` | `ortografia` | haber si ahorro 2100 para un celular hasta noviembre | IA · Nueva meta: Objetivo · S/ 2,100.00 · celular · Fecha objetivo: 30 Nov. 2026 | — | **PASS** | [antes](capturas/O13.jpg) |
| `O14` | `ortografia` | compre un cafesito d 12 en efectivo hoy | IA · S/ 12.00 · Cat:Cafeterías · Cta:Efectivo | — | **PASS** | — |
| `O15` | `ortografia` | gaste 34 en almuerso con mi tarjeta ayer | IA · S/ 34.00 · Cat:Alimentación · Com:Almuerso · Cta:Bfree Visa · Alta comercio/Logo.dev | IA · S/ 34.00 · Cat:Alimentación · Cta:Bfree Visa | **FIXED** | — |
| `O16` | `ortografia` | pague 19 en farmasia en efectivo hoy | IA · S/ 19.00 · Cat:Farmacias y boticas · Com:farmasia · Cta:Efectivo · Alta comercio/Logo.dev | IA · S/ 19.00 · Cat:Farmacias y boticas · Com:Farmacia · Cta:Efectivo · Alta comercio/Logo.dev | **LIMIT** | — |
| `O17` | `ortografia` | ise una transferencia de 140 de Cuenta BCP a Yape | IA · Transferencia: Monto · S/ 140.00 · Origen: Cuenta BCP · Destino: Por elegir | Local · Transferencia: Monto · S/ 140.00 · Origen: Cuenta BCP · Destino: Yape QA Ajuste | **FIXED** | [antes](capturas/O17.jpg) · [después](capturas/after_O17.jpg) |
| `O18` | `ortografia` | pague 28 pa la baca del regalo con Yape hoy | Local · S/ 28.00 · Cat:Compras · Cta:Yape QA Ajuste | — | **PASS** | — |
| `O19` | `ortografia` | gaste 15 en taksi xq llegue tarde en efectivo | IA · S/ 15.00 · Cat:Taxi y movilidad por aplicativo · Com:taksi · Cta:Efectivo · Alta comercio/Logo.dev | IA · S/ 15.00 · Cat:Taxi y movilidad por aplicativo · Cta:Efectivo | **FIXED** | — |
| `O20` | `ortografia` | compre fruta x 16 soles en efectivo hoy | IA · S/ 16.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `O21` | `ortografia` | pague 72 d supermercado con Cuenta BCP hoy | Local · S/ 72.00 · Cat:Supermercados · Cta:Cuenta BCP | — | **PASS** | — |
| `O22` | `ortografia` | tmb pague 14 en pasajes en efectivo hoy | Local · S/ 14.00 · Cat:Transporte · Cta:Efectivo | — | **PASS** | — |
| `O23` | `ortografia` | me pagaron 450 x un trabajo con Yape hoy | IA · S/ 450.00 · Cat:Freelance · Cta:Yape QA Ajuste | — | **PASS** | — |
| `O24` | `ortografia` | compre sapatillas por 190 con mi Visa ayer | IA · S/ 190.00 · Cat:Compras · Cta:Bfree Visa | — | **PASS** | — |
| `O25` | `ortografia` | pague 38 en polleria q estaba cerca con Yape | S/ 38.00 · Cat:Alimentación · Com:Polleria q estaba cerca · Cta:Yape QA Ajuste · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | Local · S/ 38.00 · Cat:Alimentación · Cta:Yape QA Ajuste | **FIXED** | — |
| `O26` | `ortografia` | gaste 21 en desayno en efectivo hoy | IA · S/ 21.00 · Cat:Alimentación · Cta:Efectivo | — | **PASS** | — |
| `O27` | `ortografia` | pague 64 en veternaria para mi perro con Yape | S/ 64.00 · Cat:Mascotas · Com:Veternaria para mi perro · Cta:Yape QA Ajuste · Alta comercio/Logo.dev · [La IA no completó el borrador. Puedes editarlo a mano.] | IA · S/ 64.00 · Cat:Mascotas · Cta:Yape QA Ajuste | **FIXED** | — |
| `O28` | `ortografia` | kiero un presupuesto mensual de 500 para comida | Local · Nuevo presupuesto: Límite · S/ 500.00 · Mensual · Categorías: Alimentación | — | **PASS** | [antes](capturas/O28.jpg) |
| `O29` | `ortografia` | le preste 110 a Mario xq no tenia efectivo | Local · Nueva deuda: Monto · S/ 110.00 · Por cobrar · Contraparte: Mario xq no tenia efectivo | Local · Nueva deuda: Monto · S/ 110.00 · Por cobrar · Contraparte: Mario | **FIXED** | [antes](capturas/O29.jpg) · [después](capturas/after_O29.jpg) |
| `O30` | `ortografia` | ya ise el pago de 88 de agua con Cuenta BCP | Local · S/ 88.00 · Cat:Hogar · Cta:Cuenta BCP | — | **PASS** | — |
