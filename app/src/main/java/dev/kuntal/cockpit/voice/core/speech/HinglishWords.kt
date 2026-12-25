package dev.kuntal.cockpit.voice.core.speech

/** The spellings [HinglishScript] uses, as the grammar's phrases spell them. `hindi=latin`, with `_` for a space. */
internal object HinglishWords {
    /** Said as one thing, spelled as another. Before the words. */
    val PHRASES = listOf("ए आर रहमान" to "a r rahman", "ए.आर. रहमान" to "a r rahman", "ए टी एम" to "atm", "कोरा मंगला" to "koramangala")

    const val TABLE = """
बजाओ=bajao बजाना=bajana बजा=baja लगाओ=lagao लगा=laga लगाना=lagana चलाओ=chalao चला=chala चलाना=chalana सुनाओ=sunao सुना=suna चलो=chalo
चलते=chalte चलना=chalna चल=chal चलिए=chaliye चलिये=chaliye करो=karo कर=kar कीजिए=kijiye कीजिये=kijiye करना=karna करनी=karni दो=do दीजिए=dijiye
दे=de देना=dena खोलो=kholo खोल=khol खोलिए=kholiye खुला=khula बंद=band बन्द=band रोको=roko रोक=rok रुको=ruko रुक=ruk दिखाओ=dikhao दिखा=dikha
दिखाना=dikhana बताओ=batao बता=bata बताना=batana ढूंढो=dhundo ढूंढ=dhund ढूँढो=dhundo ढूंढना=dhundna खोजो=dhundo बढ़ाओ=badhao बढ़ा=badha बढ़ाना=badhana घटाओ=ghatao
बदलो=badlo बदल=badal बदलना=badalna हटाओ=hatao हटा=hata भेजो=bhejo भेज=bhej जाओ=jao जाना=jaana जा=ja जाने=jaane आओ=aao आना=aana लाओ=lao ले=le लो=lo
मिलाओ=milao मिला=mila रखो=rakho रख=rakh रहने=rehne छोड़ो=chhodo छोड़=chhod याद=yaad भूल=bhool दिलाना=dilana दिलाओ=dilao डालो=dalo जोड़ो=jodo
है=hai हैं=hain हूं=hoon हो=ho था=tha थी=thi थे=the होगा=hoga होगी=hogi होगे=hoge रहा=raha रही=rahi रहे=rahe रहेगा=rahega रहेगी=rahegi गया=gaya गई=gayi
का=ka की=ki के=ke को=ko से=se में=mein पर=par पे=pe तक=tak और=aur या=ya भी=bhi तो=to ही=hi ना=na न=na मत=mat नहीं=nahi कोई=koi कुछ=kuch
मैं=main मुझे=mujhe मुझको=mujhko मेरा=mera मेरी=meri मेरे=mere हम=hum हमें=humein हमारा=hamara आप=aap तुम=tum तू=tu ये=ye यह=yeh वो=wo वह=woh
इस=is इसे=ise इसको=isko उस=us उसे=use उसको=usko यहां=yahan वहां=wahan कहां=kahan कहीं=kahin क्या=kya क्यों=kyun कब=kab कौन=kaun कौनसा=kaunsa कैसा=kaisa
कैसी=kaisi कैसे=kaise कितना=kitna कितनी=kitni कितने=kitne किसी=kisi किस=kis जो=jo जब=jab अब=ab अभी=abhi आज=aaj कल=kal परसों=parson बाद=baad पहले=pehle
फिर=phir दोबारा=dobara वापस=wapas जल्दी=jaldi धीरे=dheere तेज़=tez थोड़ा=thoda थोड़ी=thodi ज़्यादा=zyada कम=kam पूरा=poora पूरी=poori आधा=aadha
आधी=aadhi ज़रा=zara बहुत=bahut सब=sab सारे=saare सारी=saari सबसे=sabse सभी=sabhi अच्छा=acha अच्छी=achhi अच्छे=achhe ख़राब=kharab नया=naya नई=nayi नए=naye पुराना=purana
पुराने=purane पुरानी=purani बड़ा=bada छोटा=chhota ठीक=theek बिल्कुल=bilkul हां=haan हाँ=haan हाँजी=haanji जी=ji यार=yaar भाई=bhai चाहिए=chahiye चाहिये=chahiye
वाला=wala वाली=wali वाले=wale अगला=agla अगली=agli अगले=agle पिछला=pichla पिछली=pichli पिछले=pichle आखिरी=aakhri आख़िरी=aakhri पास=paas आसपास=aaspaas
आगे=aage पीछे=peeche बाएं=baayein दाएं=daayein सीधा=seedha ऊपर=upar नीचे=neeche अंदर=andar बाहर=bahar साथ=saath लिए=liye बिना=bina बारे=baare
गाना=gaana गाने=gaane गानों=gaanon गीत=geet आवाज़=awaaz आवाज=awaaz संगीत=sangeet रास्ता=rasta रास्ते=raste घर=ghar गाड़ी=gaadi नक्शा=naksha नक़्शा=naksha मौसम=mausam
बारिश=baarish समय=samay बजे=baje बजा=baja मिनट=minute घंटा=ghanta घंटे=ghante दिन=din रात=raat सुबह=subah शाम=shaam हफ्ते=hafte महीने=mahine तारीख=tareekh
मंज़िल=manzil बत्ती=batti खिड़की=khidki दरवाज़ा=darwaza दुकान=dukaan अस्पताल=aspatal खाना=khana पानी=paani चाय=chai दवाई=dawai बचा=bacha बची=bachi बचे=bache
चालू=chalu शुरू=shuru खत्म=khatam ख़त्म=khatam दूर=door देर=der पहुंचेंगे=pahunchenge पहुंचूंगा=pahunchunga लगेगा=lagega लगेगी=lagegi पसंद=pasand
मज़ेदार=mazedaar कहानी=kahani चुटकुला=chutkula शायरी=shayari ख़बर=khabar बात=baat बातें=baatein नाम=naam शुक्रिया=shukriya धन्यवाद=dhanyavaad नमस्ते=namaste
मां=maa माँ=maa पापा=papa मम्मी=mummy दीदी=didi भैया=bhaiya बीवी=biwi पत्नी=patni पति=pati दोस्त=dost
शून्य=zero एक=ek तीन=teen चार=char पांच=paanch छह=chhe छः=chhe छे=chhe सात=saat आठ=aath नौ=nau दस=das ग्यारह=gyarah बारह=barah तेरह=terah चौदह=chaudah
पंद्रह=pandrah पन्द्रह=pandrah सोलह=solah सत्रह=satrah अठारह=atharah उन्नीस=unnis बीस=bees पच्चीस=pachchis तीस=tees पहला=pehla पहली=pehli दूसरा=doosra
दूसरी=doosri तीसरा=teesra तीसरी=teesri
मेग=Meg मैग=Meg हे=hey हेलो=hello हैलो=hello ओके=okay ओक=okay प्लीज़=please प्लीज=please यस=yes नो=no
प्ले=play म्यूज़िक=music म्यूजिक=music सॉन्ग=song सॉंग=song सॉन्ग्स=songs वॉल्यूम=volume वॉल्युम=volume वोल्यूम=volume फुल=full म्यूट=mute अनम्यूट=unmute
पॉज़=pause पॉज=pause स्टॉप=stop नेक्स्ट=next प्रीवियस=previous शफल=shuffle रिपीट=repeat लाइक=like वीडियो=video यूट्यूब=youtube स्पॉटिफाई=spotify
व्हाट्सएप=whatsapp वॉट्सऐप=whatsapp व्हाट्सऐप=whatsapp ऐप=app ऐप्स=apps एप=app मैप=map मैप्स=maps गूगल=google नेविगेशन=navigation नेविगेट=navigate डेस्टिनेशन=destination
सेट=set कॉल=call फोन=phone फ़ोन=phone मैसेज=message सेंड=send स्क्रीन=screen सेटिंग=setting सेटिंग्स=settings होम=home ऑफिस=office ऑफ़िस=office
एयरपोर्ट=airport एरपोर्ट=airport स्टेशन=station मेट्रो=metro हॉस्पिटल=hospital होटल=hotel रेस्टोरेंट=restaurant मॉल=mall पार्किंग=parking एटीएम=atm
पेट्रोल=petrol पंप=pump पम्प=pump डीजल=diesel डीज़ल=diesel लीटर=litre रुपये=rupees रुपए=rupees टायर=tyre टायर्स=tyres प्रेशर=pressure बैटरी=battery इंजन=engine सर्विस=service फ्यूल=fuel
माइलेज=mileage ट्रिप=trip ट्रिप्स=trips रिसेट=reset रीसेट=reset डिलीट=delete रेडियो=radio एफएम=fm ट्रैफिक=traffic ट्रैफ़िक=traffic मोड=mode नाइट=night डे=day डार्क=dark थीम=theme
ब्राइटनेस=brightness ऑन=on ऑफ=off ऑफ़=off रूट=route कैंसल=cancel कैंसिल=cancel क्रिकेट=cricket रोमांटिक=romantic न्यू=new एंड=and एसी=ac लाइट=light
क्विक=quick पैनल=panel बूस्ट=boost व्यू=view ज़ूम=zoom आउट=out इन=in वाईफाई=wifi वाई-फाई=wifi ब्लूटूथ=bluetooth हॉटस्पॉट=hotspot स्पीड=speed मीटर=meter रेंज=range
ब्राइट=bright ऑटो=auto स्पीकर=speaker माइक=mic बास=bass प्लेलिस्ट=playlist पॉडकास्ट=podcast न्यूज़=news फेसबुक=facebook इंस्टाग्राम=instagram कैमरा=camera कैलेंडर=calendar चैट=chat
सिटी=city रोड=road पार्क=park टेक=tech बैंक=bank स्कूल=school मेडिकल=medical फार्मेसी=pharmacy नियरेस्ट=nearest हाईवे=highway टोल=toll लेआउट=layout इलेक्ट्रॉनिक=electronic
हाईलाइट्स=highlights लेफ्ट=left राइट=right फ्रंट=front बैक=back क्लोज=close क्लोज़=close ओपन=open स्टार्ट=start स्विच=switch टर्न=turn हेडलाइट=headlight मिनी=mini स्प्लिट=split
पेज=page रोशनी=roshni डिस्प्ले=display नाईट=night क्रूज़=cruise व्हॉट्सएप=whatsapp शीशा=sheesha पंखा=pankha विंडो=window
फर्स्ट=first सेकंड=second सेकेंड=second थर्ड=third फोर्थ=fourth फिफ्थ=fifth सिक्स्थ=sixth सेवंथ=seventh एट्थ=eighth ब्लॉक=block फेज=phase
फेज़=phase स्टेज=stage सेक्टर=sector
क्रॉस=cross मेन=main गेट=gate टावर=tower टॉवर=tower टावर्स=towers अपार्टमेंट=apartment अपार्टमेंट्स=apartments सर्कल=circle जंक्शन=junction
सिग्नल=signal फ्लाईओवर=flyover ब्रिज=bridge
मार्केट=market टेंपल=temple टेम्पल=temple मंदिर=mandir मस्जिद=masjid चर्च=church लेक=lake गार्डन=garden कॉलेज=college यूनिवर्सिटी=university
क्लिनिक=clinic स्टोर=store शॉप=shop
सुपरमार्केट=supermarket कैफे=cafe कैफ़े=cafe कॉफी=coffee कॉफ़ी=coffee बेकरी=bakery पिज़्ज़ा=pizza पिज्जा=pizza बर्गर=burger बस=bus स्टैंड=stand
टर्मिनल=terminal ईस्ट=east वेस्ट=west नॉर्थ=north साउथ=south
आउटर=outer इनर=inner रिंग=ring एग्जिट=exit सेंटर=centre सेंट्रल=central कॉम्प्लेक्स=complex कॉलोनी=colony एवेन्यू=avenue स्ट्रीट=street
सोसाइटी=society
अमेज़न=amazon स्विगी=swiggy ज़ोमैटो=zomato उबर=uber ओला=ola फोनपे=phonepe पेटीएम=paytm फ्लिपकार्ट=flipkart
फूल=phool फल=phal फीट=feet
बेंगलुरु=bengaluru बैंगलोर=bangalore बेंगलोर=bangalore इंदिरानगर=indiranagar इंदिरा=indira कोरमंगला=koramangala व्हाइटफील्ड=whitefield वाइटफील्ड=whitefield मराठाहल्ली=marathahalli
मराथाहल्ली=marathahalli जयनगर=jayanagar हेब्बल=hebbal येलहंका=yelahanka मल्लेश्वरम=malleshwaram राजाजीनगर=rajajinagar बेलंदूर=bellandur मैसूर=mysore बनशंकरी=banashankari
मैजेस्टिक=majestic दिल्ली=delhi मुंबई=mumbai चेन्नई=chennai हैदराबाद=hyderabad
अरिजीत=arijit अरिजित=arijit सिंह=singh लता=lata मंगेशकर=mangeshkar किशोर=kishore कुमार=kumar रहमान=rahman श्रेया=shreya घोषाल=ghoshal मोहम्मद=mohammed रफ़ी=rafi
सोनू=sonu निगम=nigam आतिफ=atif असलम=aslam कोल्डप्ले=coldplay केसरिया=kesariya दीपक=deepak दीपिका=deepika वेंकटेश=venkatesh मूर्ति=murthy अनन्या=ananya
घड़ी=ghadi चौबीस=chaubis अलर्ट=alert अलर्ट्स=alerts बोलना=bolna टाइल=tile शॉर्टकट=shortcut मील=miles एनिमेशन=animation चमक=chamak पचास=pachas ड्राइव=drive स्कोर=score सिम्युलेटर=simulator तापमान=temperature सेल्सियस=celsius प्रतिशत=percent थीम=theme मिडनाइट=midnight नेटफ्लिक्स=netflix
सौ=sau स्पोटिफाई=spotify चालीस=chalis साठ=saath सत्तर=sattar अस्सी=assi नब्बे=nabbe हजार=hazaar डिफॉल्ट=default किलोमीटर=kilometres
थीम्स=themes डायल=dial नियॉन=neon रेन=rain मानसून=monsoon मॉनसून=monsoon डेलाइट=daylight ग्रेफाइट=graphite ऑरोरा=aurora अरोरा=aurora
कोंकण=konkan जंतर=jantar मंतर=mantar उकियो=ukiyo नात्सु=natsu नात्सू=natsu स्टारलाइट=starlite फोर्ड=ford पोस्ट=post ब्लैक=black कलर=colour
वॉलपेपर=wallpaper सरप्राइज़=surprise आर्काना=arcana टिम्बरलाइन=timberline ओलेड=oled पिक्चर=picture
सन=sun क्रेस्ट=crest ड्रैगन=dragon टाइड=tide आयरन=iron कॉस्मिक=cosmic क्लिफ्स=cliffs टाइगर=tiger माउंटेन=mountain लावा=lava पर्ल=pearl व्हीट=wheat वीट=wheat स्टॉर्म=storm
रेड=red वाइल्ड=wild स्टैलियन=stallion घोस्ट=ghost सी=sea फायर=fire वॉच=watch हेजरो=hedgerow विट्राइल=vitrail विट्रेल=vitrail वित्राय=vitrail
एक्सीडेंट=accident एक्सिडेंट=accident एम्बुलेंस=ambulance एंबुलेंस=ambulance मैकेनिक=mechanic इमरजेंसी=emergency पंचर=puncture
पुलिस=police पोलिस=police ब्रिगेड=brigade ऐक्सिडेंट=accident अम्बुलेंस=ambulance अंबुलेंस=ambulance ऐम्बुलेंस=ambulance ऐंबुलेंस=ambulance
यही=yahi वही=wahi
"""
}
