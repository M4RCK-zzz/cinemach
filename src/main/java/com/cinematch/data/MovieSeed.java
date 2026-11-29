package com.cinematch.data;

import com.cinematch.model.AgeRating;
import com.cinematch.model.Movie;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Catálogo inicial (240 títulos). Se carga solo la primera vez que arranca la aplicación;
 * después el catálogo vive en {@code data/movies.tsv} y se administra desde el panel.
 * Formato: título | título original | año | géneros | dirección | clasificación | minutos | sinopsis
 */
public final class MovieSeed {

    private MovieSeed() {
    }

    private static final String DATA = """
El Padrino|The Godfather|1972|Crimen,Drama|Francis Ford Coppola|+16|175|El patriarca de una familia mafiosa entrega el poder al hijo que nunca quiso heredarlo.
El Padrino II|The Godfather Part II|1974|Crimen,Drama|Francis Ford Coppola|+16|202|Michael consolida su imperio mientras se revela la juventud de su padre en Nueva York.
Sueños de fuga|The Shawshank Redemption|1994|Drama|Frank Darabont|+16|142|Un banquero condenado por error encuentra esperanza y amistad tras los muros de la prisión.
Batman: El caballero de la noche|The Dark Knight|2008|Acción,Crimen,Drama|Christopher Nolan|+13|152|Batman enfrenta a un criminal anárquico que pone a prueba los límites de Ciudad Gótica.
Tiempos violentos|Pulp Fiction|1994|Crimen,Drama|Quentin Tarantino|+18|154|Historias cruzadas de sicarios, boxeadores y ladrones en Los Ángeles.
La lista de Schindler|Schindler's List|1993|Drama,Historia,Guerra|Steven Spielberg|+16|195|Un empresario alemán arriesga todo para salvar a más de mil judíos del Holocausto.
El señor de los anillos: La comunidad del anillo|The Lord of the Rings: The Fellowship of the Ring|2001|Aventura,Fantasía|Peter Jackson|+13|178|Un joven hobbit emprende el viaje para destruir un anillo de poder oscuro.
El señor de los anillos: Las dos torres|The Lord of the Rings: The Two Towers|2002|Aventura,Fantasía|Peter Jackson|+13|179|La comunidad dividida resiste el avance de Saruman sobre los pueblos libres.
El señor de los anillos: El retorno del rey|The Lord of the Rings: The Return of the King|2003|Aventura,Fantasía|Peter Jackson|+13|201|La batalla final por la Tierra Media se decide a las puertas de Mordor.
El club de la pelea|Fight Club|1999|Drama|David Fincher|+18|139|Un oficinista insomne funda un club clandestino que se le escapa de las manos.
Forrest Gump|Forrest Gump|1994|Drama,Romance|Robert Zemeckis|+13|142|Un hombre de corazón noble atraviesa sin querer décadas clave de la historia de EE. UU.
El origen|Inception|2010|Ciencia ficción,Acción,Suspenso|Christopher Nolan|+13|148|Un ladrón de secretos debe implantar una idea en los sueños de un heredero.
Matrix|The Matrix|1999|Ciencia ficción,Acción|Lana y Lilly Wachowski|+16|136|Un hacker descubre que el mundo es una simulación controlada por máquinas.
Buenos muchachos|Goodfellas|1990|Crimen,Drama|Martin Scorsese|+18|146|Tres décadas en la vida de un joven que crece dentro de la mafia.
Interestelar|Interstellar|2014|Ciencia ficción,Drama,Aventura|Christopher Nolan|+13|169|Exploradores cruzan un agujero de gusano para buscar un nuevo hogar para la humanidad.
Pecados capitales|Se7en|1995|Crimen,Suspenso,Misterio|David Fincher|+18|127|Dos detectives persiguen a un asesino que castiga los siete pecados capitales.
El silencio de los inocentes|The Silence of the Lambs|1991|Crimen,Suspenso,Terror|Jonathan Demme|+18|118|Una agente del FBI pide ayuda a un brillante psiquiatra caníbal.
Rescatando al soldado Ryan|Saving Private Ryan|1998|Guerra,Drama|Steven Spielberg|+16|169|Tras el Día D, un pelotón busca a un soldado cuyos hermanos murieron en combate.
Gladiador|Gladiator|2000|Acción,Drama,Historia|Ridley Scott|+16|155|Un general traicionado se convierte en gladiador para vengar a su familia.
El rey león|The Lion King|1994|Animación,Familia,Aventura|Roger Allers y Rob Minkoff|ATP|88|Un joven león debe aceptar su destino y recuperar el reino de su padre.
Volver al futuro|Back to the Future|1985|Ciencia ficción,Comedia,Aventura|Robert Zemeckis|ATP|116|Un adolescente viaja al pasado y pone en riesgo el romance de sus padres.
Parásitos|Parasite|2019|Suspenso,Drama,Comedia|Bong Joon-ho|+16|132|Una familia pobre se infiltra poco a poco en la casa de una familia adinerada.
El viaje de Chihiro|Spirited Away|2001|Animación,Fantasía,Familia|Hayao Miyazaki|ATP|125|Una niña queda atrapada en un mundo de espíritus y debe rescatar a sus padres.
Terminator 2: El juicio final|Terminator 2: Judgment Day|1991|Ciencia ficción,Acción|James Cameron|+16|137|Un cyborg reprogramado protege al futuro líder de la resistencia humana.
Alien: El octavo pasajero|Alien|1979|Terror,Ciencia ficción|Ridley Scott|+16|117|La tripulación de una nave de carga es acechada por una criatura letal.
Aliens: El regreso|Aliens|1986|Ciencia ficción,Acción,Terror|James Cameron|+16|137|Ripley vuelve al planeta de la criatura acompañada de marines coloniales.
Psicosis|Psycho|1960|Terror,Suspenso,Misterio|Alfred Hitchcock|+16|109|Una secretaria en fuga se detiene en un motel administrado por un hombre extraño.
La ventana indiscreta|Rear Window|1954|Suspenso,Misterio|Alfred Hitchcock|+13|112|Un fotógrafo inmovilizado sospecha que su vecino cometió un crimen.
Vértigo|Vertigo|1958|Suspenso,Misterio,Romance|Alfred Hitchcock|+13|128|Un detective con miedo a las alturas se obsesiona con una mujer misteriosa.
Ciudadano Kane|Citizen Kane|1941|Drama,Misterio|Orson Welles|ATP|119|Un periodista investiga la última palabra de un magnate de la prensa.
Casablanca|Casablanca|1942|Drama,Romance,Guerra|Michael Curtiz|ATP|102|En plena guerra, el dueño de un café reencuentra al amor de su vida.
Lo que el viento se llevó|Gone with the Wind|1939|Drama,Romance,Historia|Victor Fleming|ATP|238|Una mujer obstinada sobrevive a la Guerra Civil estadounidense y sus secuelas.
2001: Odisea del espacio|2001: A Space Odyssey|1968|Ciencia ficción,Aventura|Stanley Kubrick|ATP|149|Un viaje a Júpiter guiado por una computadora y un enigmático monolito.
El resplandor|The Shining|1980|Terror,Suspenso|Stanley Kubrick|+16|146|Un escritor cuida un hotel aislado en invierno y pierde la cordura.
La naranja mecánica|A Clockwork Orange|1971|Crimen,Ciencia ficción,Drama|Stanley Kubrick|+18|136|Un joven violento es sometido a un experimento de condicionamiento.
Taxi Driver|Taxi Driver|1976|Crimen,Drama|Martin Scorsese|+18|114|Un veterano solitario recorre de noche una Nueva York que lo consume.
Apocalipsis ahora|Apocalypse Now|1979|Guerra,Drama|Francis Ford Coppola|+16|147|Un capitán remonta un río en Vietnam para eliminar a un coronel renegado.
Tiburón|Jaws|1975|Suspenso,Aventura,Terror|Steven Spielberg|+13|124|Un pueblo costero es aterrorizado por un gran tiburón blanco.
E.T., el extraterrestre|E.T. the Extra-Terrestrial|1982|Ciencia ficción,Familia,Aventura|Steven Spielberg|ATP|115|Un niño esconde a un extraterrestre perdido y lo ayuda a volver a casa.
Jurassic Park|Jurassic Park|1993|Aventura,Ciencia ficción|Steven Spielberg|+13|127|Un parque temático con dinosaurios clonados se sale de control.
Los cazadores del arca perdida|Raiders of the Lost Ark|1981|Aventura,Acción|Steven Spielberg|+13|115|Indiana Jones compite contra los nazis por una reliquia legendaria.
La guerra de las galaxias|Star Wars|1977|Ciencia ficción,Aventura,Fantasía|George Lucas|ATP|121|Un granjero se une a la rebelión para rescatar a una princesa y destruir una estación de combate.
El imperio contraataca|The Empire Strikes Back|1980|Ciencia ficción,Aventura,Fantasía|Irvin Kershner|ATP|124|La rebelión huye del Imperio mientras Luke entrena para ser Jedi.
El regreso del Jedi|Return of the Jedi|1983|Ciencia ficción,Aventura,Fantasía|Richard Marquand|ATP|131|La batalla decisiva contra el Imperio y el último enfrentamiento entre padre e hijo.
Blade Runner|Blade Runner|1982|Ciencia ficción,Suspenso|Ridley Scott|+16|117|Un cazador debe retirar a androides fugitivos en una Los Ángeles futurista.
Blade Runner 2049|Blade Runner 2049|2017|Ciencia ficción,Drama|Denis Villeneuve|+16|164|Un nuevo blade runner descubre un secreto capaz de cambiar la sociedad.
Mad Max: Furia en el camino|Mad Max: Fury Road|2015|Acción,Ciencia ficción,Aventura|George Miller|+16|120|Una persecución sin tregua por un desierto postapocalíptico.
Duna|Dune|2021|Ciencia ficción,Aventura|Denis Villeneuve|+13|155|El heredero de una casa noble llega al planeta más peligroso del universo.
Duna: Parte dos|Dune: Part Two|2024|Ciencia ficción,Aventura|Denis Villeneuve|+13|166|Paul se une a los Fremen para vengarse de quienes destruyeron a su familia.
La llegada|Arrival|2016|Ciencia ficción,Drama,Misterio|Denis Villeneuve|+13|116|Una lingüista intenta comunicarse con visitantes extraterrestres.
Ex Machina|Ex Machina|2014|Ciencia ficción,Suspenso|Alex Garland|+16|108|Un programador evalúa si una inteligencia artificial es realmente consciente.
Her|Her|2013|Romance,Drama,Ciencia ficción|Spike Jonze|+16|126|Un escritor solitario se enamora de su sistema operativo.
Eterno resplandor de una mente sin recuerdos|Eternal Sunshine of the Spotless Mind|2004|Romance,Drama,Ciencia ficción|Michel Gondry|+13|108|Una pareja borra sus recuerdos mutuos tras una ruptura dolorosa.
Amélie|Amélie|2001|Comedia,Romance|Jean-Pierre Jeunet|+13|122|Una joven parisina decide mejorar en secreto la vida de los demás.
La La Land: Una historia de amor|La La Land|2016|Musical,Romance,Drama|Damien Chazelle|ATP|128|Un pianista y una aspirante a actriz persiguen sus sueños en Los Ángeles.
Whiplash: Música y obsesión|Whiplash|2014|Drama,Musical|Damien Chazelle|+13|106|Un joven baterista se enfrenta a un instructor implacable.
Titanic|Titanic|1997|Romance,Drama|James Cameron|+13|194|Un romance entre clases sociales a bordo del transatlántico condenado.
Avatar|Avatar|2009|Ciencia ficción,Aventura,Acción|James Cameron|+13|162|Un marine parapléjico vive entre los nativos de Pandora a través de un avatar.
Avatar: El camino del agua|Avatar: The Way of Water|2022|Ciencia ficción,Aventura|James Cameron|+13|192|La familia Sully busca refugio entre los clanes del océano de Pandora.
Toy Story|Toy Story|1995|Animación,Familia,Comedia|John Lasseter|ATP|81|Un vaquero de juguete teme ser reemplazado por un nuevo guardián espacial.
Toy Story 2|Toy Story 2|1999|Animación,Familia,Comedia|John Lasseter|ATP|92|Los juguetes emprenden un rescate cuando Woody es robado por un coleccionista.
Toy Story 3|Toy Story 3|2010|Animación,Familia,Comedia|Lee Unkrich|ATP|103|Con Andy en la universidad, los juguetes terminan en una guardería caótica.
Buscando a Nemo|Finding Nemo|2003|Animación,Familia,Aventura|Andrew Stanton|ATP|100|Un pez payaso cruza el océano para encontrar a su hijo.
WALL·E|WALL-E|2008|Animación,Ciencia ficción,Familia|Andrew Stanton|ATP|98|Un robot limpiador solitario sigue a una sonda hasta el espacio.
Up: Una aventura de altura|Up|2009|Animación,Aventura,Familia|Pete Docter|ATP|96|Un anciano ata globos a su casa para cumplir una promesa de juventud.
Intensa-Mente|Inside Out|2015|Animación,Comedia,Familia|Pete Docter|ATP|95|Las emociones de una niña intentan guiarla durante una mudanza difícil.
Coco|Coco|2017|Animación,Familia,Musical|Lee Unkrich|ATP|105|Un niño músico viaja a la Tierra de los Muertos en busca de su tatarabuelo.
Ratatouille|Ratatouille|2007|Animación,Comedia,Familia|Brad Bird|ATP|111|Una rata con talento culinario sueña con cocinar en París.
Los increíbles|The Incredibles|2004|Animación,Acción,Familia|Brad Bird|ATP|115|Una familia de superhéroes retirados vuelve a la acción.
Monsters, Inc.|Monsters, Inc.|2001|Animación,Comedia,Familia|Pete Docter|ATP|92|Dos monstruos descubren que los niños no son tan peligrosos como creían.
Shrek|Shrek|2001|Animación,Comedia,Fantasía|Andrew Adamson y Vicky Jenson|ATP|90|Un ogro gruñón acepta rescatar a una princesa para recuperar su pantano.
Shrek 2|Shrek 2|2004|Animación,Comedia,Fantasía|Andrew Adamson|ATP|93|Shrek conoce a sus suegros en el reino de Muy Muy Lejano.
Cómo entrenar a tu dragón|How to Train Your Dragon|2010|Animación,Aventura,Fantasía|Dean DeBlois y Chris Sanders|ATP|98|Un joven vikingo se hace amigo del dragón que debía cazar.
Frozen: Una aventura congelada|Frozen|2013|Animación,Musical,Fantasía|Chris Buck y Jennifer Lee|ATP|102|Una princesa busca a su hermana, cuyos poderes congelaron el reino.
La bella y la bestia|Beauty and the Beast|1991|Animación,Romance,Musical|Gary Trousdale y Kirk Wise|ATP|84|Una joven lectora descubre el corazón detrás de una bestia hechizada.
Aladdín|Aladdin|1992|Animación,Aventura,Musical|Ron Clements y John Musker|ATP|90|Un ladronzuelo encuentra una lámpara mágica y un genio muy particular.
Mi vecino Totoro|My Neighbor Totoro|1988|Animación,Familia,Fantasía|Hayao Miyazaki|ATP|86|Dos hermanas se mudan al campo y conocen a los espíritus del bosque.
La princesa Mononoke|Princess Mononoke|1997|Animación,Fantasía,Aventura|Hayao Miyazaki|+13|134|Un príncipe maldito queda atrapado entre los dioses del bosque y los humanos.
El castillo ambulante|Howl's Moving Castle|2004|Animación,Fantasía,Romance|Hayao Miyazaki|ATP|119|Una joven hechizada encuentra refugio en el castillo de un mago.
Spider-Man: Un nuevo universo|Spider-Man: Into the Spider-Verse|2018|Animación,Acción,Aventura|Bob Persichetti, Peter Ramsey y Rodney Rothman|ATP|117|Miles Morales descubre que no es el único Spider-Man del multiverso.
Spider-Man: A través del Spider-Verso|Spider-Man: Across the Spider-Verse|2023|Animación,Acción,Aventura|Joaquim Dos Santos, Kemp Powers y Justin K. Thompson|ATP|140|Miles viaja entre dimensiones y desafía a una sociedad de arácnidos.
Los Vengadores|The Avengers|2012|Acción,Ciencia ficción,Aventura|Joss Whedon|+13|143|Un grupo de héroes se une para frenar una invasión alienígena.
Avengers: Infinity War|Avengers: Infinity War|2018|Acción,Ciencia ficción,Aventura|Anthony y Joe Russo|+13|149|Los héroes intentan detener a un titán que busca las Gemas del Infinito.
Avengers: Endgame|Avengers: Endgame|2019|Acción,Ciencia ficción,Aventura|Anthony y Joe Russo|+13|181|Los sobrevivientes planean un último intento para revertir la catástrofe.
Iron Man|Iron Man|2008|Acción,Ciencia ficción|Jon Favreau|+13|126|Un genio de la industria armamentista construye una armadura para escapar.
Pantera Negra|Black Panther|2018|Acción,Aventura,Ciencia ficción|Ryan Coogler|+13|134|El nuevo rey de Wakanda defiende su trono y su nación.
Guardianes de la galaxia|Guardians of the Galaxy|2014|Acción,Comedia,Ciencia ficción|James Gunn|+13|121|Un grupo de inadaptados protege una poderosa esfera cósmica.
Logan|Logan|2017|Acción,Drama,Ciencia ficción|James Mangold|+16|137|Un mutante envejecido protege a una niña con poderes similares a los suyos.
Batman inicia|Batman Begins|2005|Acción,Crimen|Christopher Nolan|+13|140|Bruce Wayne se entrena para convertirse en el protector de Gótica.
Batman: El caballero de la noche asciende|The Dark Knight Rises|2012|Acción,Crimen,Drama|Christopher Nolan|+13|164|Ocho años después, Batman regresa para enfrentar a un revolucionario brutal.
Guasón|Joker|2019|Crimen,Drama,Suspenso|Todd Phillips|+16|122|Un comediante fracasado se hunde en la violencia en una ciudad en crisis.
Oppenheimer|Oppenheimer|2023|Drama,Historia|Christopher Nolan|+16|180|La vida del físico que dirigió la creación de la bomba atómica.
Dunkerque|Dunkirk|2017|Guerra,Historia,Acción|Christopher Nolan|+13|106|La evacuación de soldados aliados vista desde tierra, mar y aire.
El gran truco|The Prestige|2006|Misterio,Suspenso,Drama|Christopher Nolan|+13|130|Dos magos rivales llevan su competencia hasta extremos peligrosos.
Amnesia|Memento|2000|Misterio,Suspenso|Christopher Nolan|+16|113|Un hombre sin memoria reciente busca al asesino de su esposa.
Tenet|Tenet|2020|Acción,Ciencia ficción,Suspenso|Christopher Nolan|+13|150|Un agente aprende a manipular el flujo del tiempo para evitar una guerra.
Perdida|Gone Girl|2014|Suspenso,Misterio,Drama|David Fincher|+16|149|La desaparición de una esposa convierte a su marido en el principal sospechoso.
Red social|The Social Network|2010|Drama,Historia|David Fincher|+13|120|El nacimiento de una red social y las demandas que lo acompañaron.
Zodíaco|Zodiac|2007|Crimen,Misterio,Suspenso|David Fincher|+16|157|Un caricaturista se obsesiona con un asesino serial que nunca fue atrapado.
Los infiltrados|The Departed|2006|Crimen,Suspenso,Drama|Martin Scorsese|+18|151|Un policía encubierto y un topo de la mafia intentan descubrirse mutuamente.
El lobo de Wall Street|The Wolf of Wall Street|2013|Comedia,Crimen,Drama|Martin Scorsese|+18|180|El ascenso y caída de un corredor de bolsa adicto a los excesos.
La isla siniestra|Shutter Island|2010|Misterio,Suspenso|Martin Scorsese|+16|138|Un alguacil investiga una desaparición en un hospital psiquiátrico.
Los asesinos de la luna|Killers of the Flower Moon|2023|Crimen,Drama,Historia|Martin Scorsese|+16|206|Una serie de asesinatos golpea a la nación Osage tras descubrirse petróleo.
Bastardos sin gloria|Inglourious Basterds|2009|Guerra,Drama,Acción|Quentin Tarantino|+18|153|Un escuadrón aliado planea un golpe contra la cúpula nazi en París.
Django sin cadenas|Django Unchained|2012|Western,Drama|Quentin Tarantino|+18|165|Un esclavo liberado se vuelve cazarrecompensas para rescatar a su esposa.
Kill Bill: Volumen 1|Kill Bill: Vol. 1|2003|Acción,Crimen|Quentin Tarantino|+18|111|Una asesina despierta del coma y busca venganza contra su antiguo equipo.
Perros de reserva|Reservoir Dogs|1992|Crimen,Suspenso|Quentin Tarantino|+18|99|Tras un robo fallido, los ladrones sospechan que hay un traidor entre ellos.
Érase una vez en Hollywood|Once Upon a Time in Hollywood|2019|Comedia,Drama|Quentin Tarantino|+16|161|Un actor en declive y su doble recorren el Hollywood de 1969.
Sin lugar para los débiles|No Country for Old Men|2007|Crimen,Suspenso,Western|Joel y Ethan Coen|+16|122|Un cazador encuentra dinero del narcotráfico y es perseguido por un asesino implacable.
Fargo|Fargo|1996|Crimen,Suspenso,Comedia|Joel y Ethan Coen|+16|98|Un secuestro mal planeado desata una cadena de crímenes en la nieve.
El gran Lebowski|The Big Lebowski|1998|Comedia,Crimen|Joel y Ethan Coen|+16|117|Un vago amante del boliche es confundido con un millonario.
Petróleo sangriento|There Will Be Blood|2007|Drama|Paul Thomas Anderson|+16|158|Un ambicioso buscador de petróleo construye un imperio a cualquier precio.
El gran hotel Budapest|The Grand Budapest Hotel|2014|Comedia,Aventura|Wes Anderson|+13|99|Un conserje legendario y su botones se ven envueltos en el robo de un cuadro.
Moonrise Kingdom: Un reino bajo la luna|Moonrise Kingdom|2012|Comedia,Romance,Aventura|Wes Anderson|+13|94|Dos niños se fugan juntos y todo un pueblo sale a buscarlos.
El laberinto del fauno|Pan's Labyrinth|2006|Fantasía,Drama,Guerra|Guillermo del Toro|+16|118|En la posguerra española, una niña descubre un mundo mágico y cruel.
La forma del agua|The Shape of Water|2017|Fantasía,Romance,Drama|Guillermo del Toro|+16|123|Una mujer muda se enamora de una criatura anfibia en un laboratorio secreto.
Roma|Roma|2018|Drama|Alfonso Cuarón|+13|135|Un año en la vida de una trabajadora doméstica en la Ciudad de México de los setenta.
Gravedad|Gravity|2013|Ciencia ficción,Suspenso|Alfonso Cuarón|+13|91|Dos astronautas quedan a la deriva tras la destrucción de su transbordador.
Niños del hombre|Children of Men|2006|Ciencia ficción,Drama,Suspenso|Alfonso Cuarón|+16|109|En un mundo estéril, un hombre protege a la primera mujer embarazada en años.
Y tu mamá también|Y tu mamá también|2001|Drama,Comedia,Romance|Alfonso Cuarón|+18|106|Dos amigos y una mujer mayor emprenden un viaje hacia una playa imaginaria.
Amores perros|Amores perros|2000|Drama,Suspenso|Alejandro González Iñárritu|+18|154|Un accidente de auto conecta tres historias en la Ciudad de México.
Birdman|Birdman|2014|Comedia,Drama|Alejandro González Iñárritu|+16|119|Un actor famoso por un superhéroe intenta reinventarse en Broadway.
El renacido|The Revenant|2015|Aventura,Drama,Western|Alejandro González Iñárritu|+16|156|Un trampero abandonado lucha por sobrevivir y vengarse.
El secreto de sus ojos|The Secret in Their Eyes|2009|Crimen,Drama,Misterio|Juan José Campanella|+16|129|Un exfuncionario judicial revive un caso que lo marcó para siempre.
Relatos salvajes|Wild Tales|2014|Comedia,Drama,Suspenso|Damián Szifron|+16|122|Seis historias de personas que pierden el control ante la injusticia.
Nueve reinas|Nine Queens|2000|Crimen,Suspenso|Fabián Bielinsky|+13|114|Dos estafadores planean vender una serie de estampillas falsas.
Ciudad de Dios|City of God|2002|Crimen,Drama|Fernando Meirelles|+18|130|Un joven fotógrafo retrata el crecimiento del crimen en una favela de Río.
Diarios de motocicleta|The Motorcycle Diaries|2004|Aventura,Drama,Historia|Walter Salles|+13|126|Dos jóvenes recorren Sudamérica en una motocicleta destartalada.
La teta asustada|The Milk of Sorrow|2009|Drama|Claudia Llosa|+13|94|Una joven peruana carga con el miedo heredado de su madre tras la violencia.
Argentina, 1985|Argentina, 1985|2022|Drama,Historia|Santiago Mitre|+13|140|Un fiscal y su joven equipo llevan a juicio a la cúpula de la dictadura.
La sociedad de la nieve|Society of the Snow|2023|Drama,Aventura,Historia|J. A. Bayona|+16|144|Los sobrevivientes de un accidente aéreo resisten en la cordillera de los Andes.
Lo imposible|The Impossible|2012|Drama,Suspenso|J. A. Bayona|+13|114|Una familia lucha por reencontrarse tras el tsunami de 2004.
El orfanato|The Orphanage|2007|Terror,Misterio,Drama|J. A. Bayona|+16|105|Una mujer regresa al orfanato de su infancia y su hijo desaparece.
Los otros|The Others|2001|Terror,Misterio|Alejandro Amenábar|+13|101|Una madre protege a sus hijos fotosensibles en una mansión inquietante.
Mar adentro|The Sea Inside|2004|Drama|Alejandro Amenábar|+13|125|Un hombre tetrapléjico lucha por el derecho a decidir sobre su vida.
Volver|Volver|2006|Drama,Comedia|Pedro Almodóvar|+16|121|Tres generaciones de mujeres enfrentan secretos familiares en La Mancha.
Todo sobre mi madre|All About My Mother|1999|Drama|Pedro Almodóvar|+16|101|Una madre viaja a Barcelona en busca del padre de su hijo fallecido.
REC|[REC]|2007|Terror|Jaume Balagueró y Paco Plaza|+18|78|Una reportera queda encerrada en un edificio donde se propaga una infección.
Oldboy|Oldboy|2003|Suspenso,Misterio,Drama|Park Chan-wook|+18|120|Un hombre liberado tras quince años de encierro busca a su captor.
Memorias de un asesino|Memories of Murder|2003|Crimen,Misterio,Drama|Bong Joon-ho|+16|132|Dos detectives rurales persiguen al primer asesino serial de Corea.
Estación zombie: Tren a Busan|Train to Busan|2016|Terror,Acción,Suspenso|Yeon Sang-ho|+16|118|Los pasajeros de un tren de alta velocidad enfrentan un brote zombi.
Los siete samuráis|Seven Samurai|1954|Acción,Drama,Aventura|Akira Kurosawa|+13|207|Un pueblo campesino contrata a siete samuráis para defenderse de bandidos.
Rashomon|Rashomon|1950|Crimen,Drama,Misterio|Akira Kurosawa|+13|88|Cuatro testigos narran versiones opuestas de un mismo crimen.
Akira|Akira|1988|Animación,Ciencia ficción,Acción|Katsuhiro Otomo|+16|124|En un Neo-Tokio caótico, un joven desarrolla poderes psíquicos devastadores.
Tu nombre|Your Name.|2016|Animación,Romance,Fantasía|Makoto Shinkai|ATP|106|Dos adolescentes desconocidos intercambian sus cuerpos mientras duermen.
Amigos intocables|The Intouchables|2011|Comedia,Drama|Olivier Nakache y Éric Toledano|+13|112|Un aristócrata tetrapléjico contrata como cuidador a un joven sin experiencia.
La vida es bella|Life Is Beautiful|1997|Comedia,Drama,Guerra|Roberto Benigni|ATP|116|Un padre usa el humor para proteger a su hijo en un campo de concentración.
Cinema Paradiso|Cinema Paradiso|1988|Drama,Romance|Giuseppe Tornatore|ATP|155|Un cineasta recuerda su infancia junto al proyeccionista de su pueblo.
El pianista|The Pianist|2002|Drama,Guerra,Historia|Roman Polanski|+16|150|Un pianista judío sobrevive a la ocupación nazi de Varsovia.
La vida de los otros|The Lives of Others|2006|Drama,Suspenso|Florian Henckel von Donnersmarck|+13|137|Un agente de la Stasi espía a un dramaturgo y empieza a cambiar.
El bueno, el malo y el feo|The Good, the Bad and the Ugly|1966|Western,Aventura|Sergio Leone|+13|178|Tres pistoleros buscan un tesoro de oro durante la Guerra Civil.
Érase una vez en el Oeste|Once Upon a Time in the West|1968|Western|Sergio Leone|+13|166|Una viuda defiende sus tierras mientras llega el ferrocarril.
Los imperdonables|Unforgiven|1992|Western,Drama|Clint Eastwood|+16|130|Un pistolero retirado acepta un último trabajo por necesidad.
Gran Torino|Gran Torino|2008|Drama|Clint Eastwood|+16|116|Un veterano gruñón termina protegiendo a sus jóvenes vecinos.
Million Dollar Baby|Million Dollar Baby|2004|Drama|Clint Eastwood|+13|132|Un entrenador veterano acepta guiar a una boxeadora decidida.
Corazón valiente|Braveheart|1995|Historia,Drama,Guerra|Mel Gibson|+16|178|William Wallace encabeza la rebelión escocesa contra Inglaterra.
Hasta el último hombre|Hacksaw Ridge|2016|Guerra,Drama,Historia|Mel Gibson|+16|139|Un médico militar que se niega a portar armas salva a decenas de soldados.
1917|1917|2019|Guerra,Drama|Sam Mendes|+16|119|Dos soldados cruzan territorio enemigo para entregar un mensaje vital.
Belleza americana|American Beauty|1999|Drama|Sam Mendes|+18|122|Un hombre en plena crisis de mediana edad sacude a su familia suburbana.
Sin novedad en el frente|All Quiet on the Western Front|2022|Guerra,Drama|Edward Berger|+16|148|Un joven soldado alemán descubre el horror de las trincheras.
Pelotón|Platoon|1986|Guerra,Drama|Oliver Stone|+18|120|Un recluta en Vietnam queda atrapado entre dos sargentos enfrentados.
Nacido para matar|Full Metal Jacket|1987|Guerra,Drama|Stanley Kubrick|+18|116|Del brutal entrenamiento de marines al combate en Vietnam.
Una mente brillante|A Beautiful Mind|2001|Drama,Romance|Ron Howard|+13|135|Un matemático genial lucha contra la esquizofrenia.
Apolo 13|Apollo 13|1995|Drama,Historia,Aventura|Ron Howard|ATP|140|Una misión lunar se convierte en una lucha por volver a la Tierra.
El código enigma|The Imitation Game|2014|Drama,Historia,Suspenso|Morten Tyldum|+13|114|Alan Turing intenta descifrar el código de la máquina Enigma.
Atrápame si puedes|Catch Me If You Can|2002|Crimen,Comedia,Drama|Steven Spielberg|+13|141|Un joven falsificador se hace pasar por piloto, médico y abogado.
La terminal|The Terminal|2004|Comedia,Drama,Romance|Steven Spielberg|ATP|128|Un viajero queda varado en un aeropuerto de Nueva York sin poder salir.
Náufrago|Cast Away|2000|Aventura,Drama|Robert Zemeckis|+13|143|Un ejecutivo sobrevive solo en una isla desierta tras un accidente aéreo.
Milagros inesperados|The Green Mile|1999|Drama,Fantasía,Crimen|Frank Darabont|+16|189|Un guardia de prisión conoce a un condenado con un don extraordinario.
Mente indomable|Good Will Hunting|1997|Drama,Romance|Gus Van Sant|+13|126|Un joven conserje con talento para las matemáticas enfrenta su pasado.
La sociedad de los poetas muertos|Dead Poets Society|1989|Drama|Peter Weir|ATP|128|Un profesor poco convencional inspira a sus alumnos a pensar por sí mismos.
The Truman Show: Historia de una vida|The Truman Show|1998|Comedia,Drama,Ciencia ficción|Peter Weir|ATP|103|Un hombre descubre que su vida entera es un programa de televisión.
Mi pobre angelito|Home Alone|1990|Comedia,Familia|Chris Columbus|ATP|103|Un niño olvidado en casa defiende su hogar de dos ladrones torpes.
Harry Potter y la piedra filosofal|Harry Potter and the Philosopher's Stone|2001|Fantasía,Aventura,Familia|Chris Columbus|ATP|152|Un niño descubre que es mago y comienza su primer año en Hogwarts.
Harry Potter y el prisionero de Azkaban|Harry Potter and the Prisoner of Azkaban|2004|Fantasía,Aventura,Familia|Alfonso Cuarón|ATP|142|Un prisionero fugado parece estar buscando a Harry.
Harry Potter y las reliquias de la muerte: Parte 2|Harry Potter and the Deathly Hallows: Part 2|2011|Fantasía,Aventura|David Yates|+13|130|La batalla final por Hogwarts enfrenta a Harry con su mayor enemigo.
Los Goonies|The Goonies|1985|Aventura,Comedia,Familia|Richard Donner|ATP|114|Un grupo de niños busca el tesoro de un pirata para salvar su barrio.
Cazafantasmas|Ghostbusters|1984|Comedia,Fantasía,Ciencia ficción|Ivan Reitman|ATP|105|Tres científicos abren un negocio para atrapar fantasmas en Nueva York.
Piratas del Caribe: La maldición del Perla Negra|Pirates of the Caribbean: The Curse of the Black Pearl|2003|Aventura,Fantasía,Acción|Gore Verbinski|+13|143|Un herrero se alía con un pirata excéntrico para rescatar a su amada.
Duro de matar|Die Hard|1988|Acción,Suspenso|John McTiernan|+16|132|Un policía queda atrapado en un rascacielos tomado por terroristas.
Depredador|Predator|1987|Acción,Ciencia ficción,Terror|John McTiernan|+16|107|Un comando en la selva es cazado por un guerrero extraterrestre.
Misión: Imposible - Repercusión|Mission: Impossible - Fallout|2018|Acción,Aventura,Suspenso|Christopher McQuarrie|+13|147|Ethan Hunt corre contra el tiempo tras una misión que salió mal.
John Wick|John Wick|2014|Acción,Crimen|Chad Stahelski|+16|101|Un asesino retirado vuelve al oficio para vengar lo último que amaba.
Top Gun: Maverick|Top Gun: Maverick|2022|Acción,Drama|Joseph Kosinski|+13|131|Un piloto veterano entrena a una nueva generación para una misión casi imposible.
Casino Royale|Casino Royale|2006|Acción,Aventura,Suspenso|Martin Campbell|+13|144|En su primera misión como 007, Bond se enfrenta a un banquero del terrorismo.
Skyfall|Skyfall|2012|Acción,Aventura,Suspenso|Sam Mendes|+13|143|La lealtad de Bond a M se pone a prueba cuando su pasado vuelve a perseguirla.
Fuego contra fuego|Heat|1995|Crimen,Acción,Drama|Michael Mann|+16|170|Un detective obsesivo persigue a un ladrón profesional igual de meticuloso.
Colateral|Collateral|2004|Crimen,Suspenso|Michael Mann|+16|120|Un taxista es obligado a llevar a un sicario durante una noche.
Drive: Amor a toda velocidad|Drive|2011|Crimen,Drama,Acción|Nicolas Winding Refn|+18|100|Un doble de riesgo que trabaja como conductor de fugas protege a su vecina.
¡Huye!|Get Out|2017|Terror,Misterio,Suspenso|Jordan Peele|+16|104|Un joven visita a la familia de su novia y descubre algo perturbador.
El conjuro|The Conjuring|2013|Terror,Misterio|James Wan|+16|112|Dos investigadores paranormales ayudan a una familia acosada en su granja.
El legado del diablo|Hereditary|2018|Terror,Drama,Misterio|Ari Aster|+18|127|Tras la muerte de la abuela, una familia desentraña un oscuro legado.
Un lugar en silencio|A Quiet Place|2018|Terror,Ciencia ficción,Suspenso|John Krasinski|+13|90|Una familia sobrevive en silencio a criaturas que cazan por el sonido.
El exorcista|The Exorcist|1973|Terror|William Friedkin|+18|122|Una madre busca ayuda cuando su hija muestra signos de posesión.
La noche de los muertos vivientes|Night of the Living Dead|1968|Terror|George A. Romero|+16|96|Un grupo de desconocidos se atrinchera en una granja ante los muertos.
Halloween|Halloween|1978|Terror,Suspenso|John Carpenter|+16|91|Un asesino escapa del psiquiátrico y vuelve a su pueblo natal.
La cosa|The Thing|1982|Terror,Ciencia ficción,Misterio|John Carpenter|+18|109|Una base antártica es infiltrada por un ser que imita a sus víctimas.
It (Eso)|It|2017|Terror,Fantasía|Andy Muschietti|+16|135|Un grupo de niños se enfrenta a una entidad que adopta la forma de un payaso.
Sexto sentido|The Sixth Sense|1999|Suspenso,Misterio,Drama|M. Night Shyamalan|+13|107|Un psicólogo infantil trata a un niño que dice ver a los muertos.
Los sospechosos de siempre|The Usual Suspects|1995|Crimen,Misterio,Suspenso|Bryan Singer|+16|106|El único sobreviviente de un golpe relata la historia de un criminal legendario.
Entre navajas y secretos|Knives Out|2019|Misterio,Comedia,Crimen|Rian Johnson|+13|130|Un detective investiga la muerte de un millonario escritor de novelas policiales.
Todo en todas partes al mismo tiempo|Everything Everywhere All at Once|2022|Ciencia ficción,Comedia,Acción|Daniel Kwan y Daniel Scheinert|+13|139|Una dueña de lavandería debe conectar con sus versiones de otros universos.
Barbie|Barbie|2023|Comedia,Fantasía|Greta Gerwig|+13|114|Una muñeca deja su mundo perfecto y descubre el mundo real.
Mujercitas|Little Women|2019|Drama,Romance|Greta Gerwig|ATP|135|Cuatro hermanas crecen y persiguen sus propios caminos tras la guerra.
Lady Bird|Lady Bird|2017|Comedia,Drama|Greta Gerwig|+13|94|Una adolescente rebelde vive su último año escolar en Sacramento.
Orgullo y prejuicio|Pride & Prejudice|2005|Romance,Drama|Joe Wright|ATP|129|Elizabeth Bennet y el señor Darcy superan sus prejuicios mutuos.
Un lugar llamado Notting Hill|Notting Hill|1999|Romance,Comedia|Roger Michell|ATP|124|Un librero de Londres se enamora de una famosa actriz de Hollywood.
Cuestión de tiempo|About Time|2013|Romance,Comedia,Fantasía|Richard Curtis|+13|123|Un joven que puede viajar en el tiempo intenta encontrar el amor.
Diario de una pasión|The Notebook|2004|Romance,Drama|Nick Cassavetes|+13|123|Un anciano lee a su esposa la historia de un amor de verano.
Antes del amanecer|Before Sunrise|1995|Romance,Drama|Richard Linklater|+13|101|Dos desconocidos pasan una noche caminando por Viena.
Boyhood: Momentos de una vida|Boyhood|2014|Drama|Richard Linklater|+13|165|Doce años en la vida de un niño, filmados a lo largo de doce años reales.
Pequeña Miss Sunshine|Little Miss Sunshine|2006|Comedia,Drama|Jonathan Dayton y Valerie Faris|+13|101|Una familia disfuncional viaja para llevar a la hija a un concurso de belleza.
Supercool|Superbad|2007|Comedia|Greg Mottola|+16|113|Dos amigos inseparables intentan conseguir bebidas para una fiesta.
¿Qué pasó ayer?|The Hangover|2009|Comedia|Todd Phillips|+16|100|Tres amigos despiertan en Las Vegas sin recordar nada y sin el novio.
Una noche en el museo|Night at the Museum|2006|Comedia,Familia,Fantasía|Shawn Levy|ATP|108|Un guardia nocturno descubre que las piezas del museo cobran vida.
Jumanji|Jumanji|1995|Aventura,Fantasía,Familia|Joe Johnston|ATP|104|Un juego de mesa libera peligros de la selva en el mundo real.
Paddington 2|Paddington 2|2017|Comedia,Familia,Aventura|Paul King|ATP|103|El osito Paddington es acusado injustamente del robo de un libro.
Wonka|Wonka|2023|Musical,Fantasía,Familia|Paul King|ATP|116|Un joven chocolatero sueña con abrir su tienda pese a un cártel del chocolate.
El gran showman|The Greatest Showman|2017|Musical,Drama|Michael Gracey|ATP|105|Un visionario crea un espectáculo que celebra a los marginados.
Bohemian Rhapsody: La historia de Freddie Mercury|Bohemian Rhapsody|2018|Musical,Drama,Historia|Bryan Singer|+13|134|El ascenso de una banda de rock británica y de su carismático cantante.
Rocky|Rocky|1976|Drama|John G. Avildsen|+13|120|Un boxeador desconocido recibe la oportunidad de pelear por el título.
Toro salvaje|Raging Bull|1980|Drama|Martin Scorsese|+16|129|La vida autodestructiva de un campeón de boxeo.
El club de los cinco|The Breakfast Club|1985|Comedia,Drama|John Hughes|+13|97|Cinco estudiantes muy distintos comparten un sábado castigados.
Todopoderoso|Bruce Almighty|2003|Comedia,Fantasía|Tom Shadyac|ATP|101|Un reportero recibe los poderes de Dios por una semana.
Zootopia|Zootopia|2016|Animación,Comedia,Aventura|Byron Howard y Rich Moore|ATP|108|Una coneja policía y un zorro estafador resuelven un misterio.
Moana: Un mar de aventuras|Moana|2016|Animación,Aventura,Musical|Ron Clements y John Musker|ATP|107|Una joven navegante surca el océano para salvar a su isla.
Encanto|Encanto|2021|Animación,Musical,Familia|Byron Howard y Jared Bush|ATP|102|La única integrante sin magia de una familia colombiana intenta salvarla.
Kung Fu Panda|Kung Fu Panda|2008|Animación,Acción,Comedia|Mark Osborne y John Stevenson|ATP|92|Un panda torpe es elegido para convertirse en el Guerrero Dragón.
El gigante de hierro|The Iron Giant|1999|Animación,Ciencia ficción,Familia|Brad Bird|ATP|86|Un niño se hace amigo de un robot gigante caído del espacio.
Robot salvaje|The Wild Robot|2024|Animación,Ciencia ficción,Familia|Chris Sanders|ATP|102|Una robot naufraga en una isla y aprende a criar a un ganso huérfano.
Intensa-Mente 2|Inside Out 2|2024|Animación,Comedia,Familia|Kelsey Mann|ATP|96|Nuevas emociones llegan a la mente de Riley en plena adolescencia.
Pobres criaturas|Poor Things|2023|Comedia,Ciencia ficción,Romance|Yorgos Lanthimos|+18|141|Una mujer revivida por un científico excéntrico descubre el mundo.
Anatomía de una caída|Anatomy of a Fall|2023|Drama,Crimen,Misterio|Justine Triet|+13|152|Una escritora es juzgada por la muerte de su esposo en los Alpes.
Godzilla Minus One|Godzilla Minus One|2023|Ciencia ficción,Acción,Drama|Takashi Yamazaki|+13|125|En el Japón de posguerra, un expiloto enfrenta a un monstruo colosal.
Gladiador II|Gladiator II|2024|Acción,Aventura,Drama|Ridley Scott|+16|148|Años después de Máximo, un nuevo gladiador desafía a los emperadores de Roma.
Furiosa: De la saga Mad Max|Furiosa: A Mad Max Saga|2024|Acción,Aventura,Ciencia ficción|George Miller|+16|148|La joven Furiosa busca volver a casa en un páramo dominado por señores de la guerra.
Cónclave|Conclave|2024|Suspenso,Drama,Misterio|Edward Berger|+13|120|Un cardenal descubre secretos mientras dirige la elección de un nuevo papa.
Anora|Anora|2024|Comedia,Drama,Romance|Sean Baker|+18|139|Una joven de Brooklyn se casa impulsivamente con el hijo de un oligarca.
Aún estoy aquí|I'm Still Here|2024|Drama,Historia|Walter Salles|+13|137|Una madre lucha por la verdad tras la desaparición de su esposo en Brasil.
Misión rescate|The Martian|2015|Ciencia ficción,Aventura,Drama|Ridley Scott|+13|144|Un astronauta abandonado en Marte usa la ciencia para sobrevivir.
""";

    public static List<Movie> movies() {
        List<Movie> list = new ArrayList<>();
        int id = 1;
        for (String line : DATA.strip().split("\\R")) {
            if (line.isBlank()) continue;
            String[] f = line.split("\\|", -1);
            if (f.length != 8) throw new IllegalStateException("Línea de catálogo inválida: " + line);
            list.add(new Movie(id++, f[0].trim(), f[1].trim(), Integer.parseInt(f[2].trim()),
                    Arrays.stream(f[3].split(",")).map(String::trim).toList(), f[4].trim(),
                    AgeRating.fromLabel(f[5]), Integer.parseInt(f[6].trim()), f[7].trim(), ""));
        }
        return list;
    }
}
