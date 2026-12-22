package fi.oph.ovara.backend.utils

import org.scalatest.flatspec.AnyFlatSpec

class NimiUtilsSpec extends AnyFlatSpec {
  "normalisoiNimi" should "capitalize the first letter and lowercase the rest" in {
    assert(NimiUtils.normalisoiNimi("MATTI") == "Matti")
    assert(NimiUtils.normalisoiNimi("matti") == "Matti")
    assert(NimiUtils.normalisoiNimi("mAtTi") == "Matti")
  }

  it should "capitalize each hyphen-separated part" in {
    assert(NimiUtils.normalisoiNimi("anna-liisa") == "Anna-Liisa")
    assert(NimiUtils.normalisoiNimi("ANNA-LIISA") == "Anna-Liisa")
  }

  it should "capitalize each space-separated part and collapse extra whitespace" in {
    assert(NimiUtils.normalisoiNimi("anna liisa") == "Anna Liisa")
    assert(NimiUtils.normalisoiNimi("  anna   liisa  ") == "Anna Liisa")
  }

  it should "handle Finnish and Swedish letters" in {
    assert(NimiUtils.normalisoiNimi("äijä") == "Äijä")
    assert(NimiUtils.normalisoiNimi("ÅSA") == "Åsa")
    assert(NimiUtils.normalisoiNimi("öRJAN") == "Örjan")
  }

  it should "not start a new part after an apostrophe" in {
    assert(NimiUtils.normalisoiNimi("d'angelo") == "D'angelo")
  }

  it should "keep an already normalized name unchanged" in {
    assert(NimiUtils.normalisoiNimi("Anna-Liisa") == "Anna-Liisa")
    assert(NimiUtils.normalisoiNimi("Matti") == "Matti")
  }

  it should "return an empty string for empty or blank input" in {
    assert(NimiUtils.normalisoiNimi("") == "")
    assert(NimiUtils.normalisoiNimi("   ") == "")
  }
}
