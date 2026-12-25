package com.rags.pace.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private val model: PayeeModel by lazy { File("src/main/assets/${PayeeModel.FILE}").inputStream().use(PayeeModel::load) }

class PayeeModelTest {
    @Test
    fun givesTheSameAnswersAsTheTrainer() {
        val cases = javaClass.getResource("/payee_model_cases.tsv")!!.readText().trim().lines().map { it.split('\t') }
        assertTrue(cases.size > 300)
        cases.forEach { (name, label, confidence) ->
            val (best, sure) = model.rank(name).first()
            assertEquals(name, label, best.name)
            assertEquals(name, confidence.toFloat(), sure, 0.0005f)
        }
    }

    @Test
    fun probabilitiesAddUpEvenForNamesItCannotRead() {
        listOf("", "9", "₹₹₹", "Sri Sai Medicals").forEach { name ->
            val ranked = model.rank(name)
            assertEquals(Category.entries.size, ranked.size)
            assertEquals(1f, ranked.sumOf { it.second.toDouble() }.toFloat(), 0.001f)
        }
    }
}

class ClassifierTest {
    private val classifier = Classifier(model)

    @Test
    fun theUsersChoiceBeatsEverything() {
        val choices = mapOf("shop@ybl" to "FUN", "zepto" to "SHOPPING")
        assertEquals(
            CategoryGuess(Category.FUN, CategorySource.YOU),
            classifier.decide("Apollo Pharmacy", payeeId = "shop@ybl", merchantCode = "5912", choices = choices),
        )
        assertEquals(Category.SHOPPING, classifier.decide("Zepto", choices = choices).category)
    }

    @Test
    fun theUpiIdTellsApartPayeesWithOneName() {
        val choices = mapOf("sai1@ybl" to "FOOD", "sai2@ybl" to "SHOPPING", "sri sai" to "SHOPPING")
        assertEquals(Category.FOOD, classifier.decide("Sri Sai", payeeId = "sai1@ybl", choices = choices).category)
        assertEquals(Category.SHOPPING, classifier.decide("Sri Sai", payeeId = "sai2@ybl", choices = choices).category)
        assertEquals(listOf("sai1@ybl", "sri sai"), Classifier.keysFor("Sri Sai", "SAI1@ybl"))
    }

    @Test
    fun theQrCodeBeatsTheName() {
        assertEquals(
            CategoryGuess(Category.GROCERIES, CategorySource.QR),
            classifier.decide("Hotel Traders", merchantCode = "5411"),
        )
        // No code, or one that says nothing, leaves the name to decide.
        assertEquals(CategorySource.NAME, classifier.decide("Paradise Biryani", merchantCode = "0000").source)
        assertEquals(CategorySource.NAME, classifier.decide("Paradise Biryani", merchantCode = "7399").source)
    }

    @Test
    fun theModelFilesNamesTheKeywordsMiss() {
        assertNull(Categorizer.match("Balaji Garments"))
        val guess = classifier.decide("Balaji Garments")
        assertEquals(Category.SHOPPING, guess.category)
        assertEquals(CategorySource.MODEL, guess.source)
        assertTrue(guess.confidence >= model.cutoff)
    }

    @Test
    fun aNewChoiceTakesEffectAtOnce() {
        assertEquals(CategorySource.UNSURE, classifier.decide("Ramesh Yadav").source)
        assertEquals(Category.FOOD, classifier.decide("Ramesh Yadav", choices = mapOf("ramesh yadav" to "FOOD")).category)
        // An entry with no name at all keeps the choice made for it too.
        assertEquals(Category.FUN, classifier.decide("", choices = mapOf("spend" to "FUN")).category)
    }

    @Test
    fun asksWithTwoOptionsWhenUnsure() {
        val guess = classifier.decide("Ramesh Yadav")
        assertEquals(CategorySource.UNSURE, guess.source)
        assertEquals(Category.OTHER, guess.category)
        assertEquals(2, guess.options.distinct().size)
        // A payment with no name or note has nothing to remember an answer by, so Pace does not ask.
        assertTrue(classifier.decide("", note = "").options.isEmpty())
    }

    @Test
    fun counterIdsSayNothingAboutTheShop() {
        listOf("paytmqr281005050101@paytm", "q512093847@ybl", "9876543210@ybl", "BHARATPE.90012345678@fbpe").forEach {
            assertEquals(it, CategorySource.UNSURE, classifier.decide(it, payeeId = it).source)
        }
        assertEquals(Category.HEALTH, classifier.decide("srisaimedicals@okaxis").category)
        assertEquals("shop@ybl", Classifier.upiIdIn(" shop@ybl "))
        assertEquals("", Classifier.upiIdIn("Paradise Biryani"))
    }

    /** tools/classifier/decide.py repeats these steps to measure them; run it again if this fails after a change. */
    @Test
    fun decidesTheSameAsThePythonCopy() {
        val cases = javaClass.getResource("/classifier_cases.tsv")!!.readText().trimEnd().lines().map { it.split('\t') }
        assertTrue(cases.size > 300)
        cases.forEach { (payee, category, source, options) ->
            val guess = classifier.decide(payee, payeeId = Classifier.upiIdIn(payee))
            assertEquals(payee, listOf(category, source, options), listOf(guess.category.name, guess.source.name, guess.options.joinToString(",") { it.name }))
        }
    }

    @Test
    fun worksWithoutTheModel() {
        val plain = Classifier(null)
        assertEquals(Category.FOOD, plain.decide("Swiggy").category)
        assertEquals(CategorySource.UNSURE, plain.decide("Balaji Garments").source)
    }
}

class MerchantCodeTest {
    @Test
    fun mapsTypesOfBusiness() {
        assertEquals(Category.FOOD, MerchantCode.category("5814"))
        assertEquals(Category.GROCERIES, MerchantCode.category("5411"))
        assertEquals(Category.TRAVEL, MerchantCode.category("5541"))
        assertEquals(Category.HEALTH, MerchantCode.category("5912"))
        assertEquals(Category.FUN, MerchantCode.category("7832"))
        assertEquals(Category.BILLS, MerchantCode.category("4900"))
        assertEquals(Category.SHOPPING, MerchantCode.category("5732"))
        listOf(null, "", "0000", "58", "abcd", "7399").forEach { assertNull(MerchantCode.category(it)) }
    }

    @Test
    fun isReadFromTheQr() {
        assertEquals("5812", Upi.parse("upi://pay?pa=shop@ybl&pn=Shop&mc=5812")!!.merchantCode)
        assertNull(Upi.parse("upi://pay?pa=friend@oksbi&mc=0000")!!.merchantCode)
        assertNull(Upi.parse("upi://pay?pa=friend@oksbi")!!.merchantCode)
    }
}

class BrandTest {
    @Test
    fun knowsBrandsAndTheirCompanyNames() {
        assertEquals(Category.FOOD, Categorizer.match("BUNDL TECHNOLOGIES"))
        assertEquals(Category.TRAVEL, Categorizer.match("ANI Technologies Pvt Ltd"))
        assertEquals(Category.GROCERIES, Categorizer.match("Swiggy Instamart"))
        assertEquals(Category.FOOD, Categorizer.match("Swiggy"))
        assertEquals(Category.HEALTH, Categorizer.match("Tata 1mg"))
        assertEquals(Category.BILLS, Categorizer.match("Tata Play"))
        assertNull(Categorizer.match("Ravi Kumar"))
    }

    @Test
    fun aBrandIsNotFoundAcrossTwoWords() {
        assertNull(Categorizer.match("Yamini Soni")) // yaMINI SOni
        assertNull(Categorizer.match("Govind Anekar")) // govIND ANEkar
        assertEquals(Category.HEALTH, Categorizer.match("Med Plus Kukatpally"))
        assertEquals(Category.FOOD, Categorizer.match("paradisebiryani"))
    }

    @Test
    fun numberedUpiIdsAreDifferentPeople() {
        val choices = mapOf("ravikumar-1@okaxis" to "FOOD")
        assertNull(Smart.similarCategory("ravikumar-2@okaxis", choices))
        assertNull(Smart.similarCategory("Ravikumar Okaxis", choices))
    }

    @Test
    fun aSharedFirstWordIsNotTheSamePayee() {
        val choices = mapOf("lakshmi tiffins" to "FOOD", "ravi kumar" to "OTHER", "lakshmi" to "FUN")
        assertNull(Smart.similarCategory("Lakshmi Medicals", choices))
        assertNull(Smart.similarCategory("Ravi Kumar Medicals", choices))
        assertEquals("FOOD", Smart.similarCategory("Lakshmi Tiffins Ameerpet", choices))
    }
}
