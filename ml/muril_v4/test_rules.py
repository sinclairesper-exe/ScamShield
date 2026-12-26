"""Unit tests for MuRIL v4 OTP, monthly-return, and safe-message rules.
These tests do not load model weights."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from pipeline import rule_monthly_return, rule_otp_request, rule_safe_normal


class OtpRequestRuleTest(unittest.TestCase):
    def test_delivery_handover_is_not_a_request(self):
        self.assertFalse(rule_otp_request(
            "Delivery wala OTP maang raha hai, main gate pe jaake bata dunga."))
        self.assertFalse(rule_otp_request(
            "डिलीवरी वाला ओटीपी माँग रहा है, मैं गेट पर जाकर बता दूँगा।"))
        self.assertFalse(rule_otp_request(
            "Please share the OTP with the delivery partner at your door."))

    def test_first_person_handover_is_not_a_request(self):
        self.assertFalse(rule_otp_request("main OTP bata dunga"))
        self.assertFalse(rule_otp_request("main OTP bata dungi"))
        self.assertFalse(rule_otp_request("मैं गेट पर जाकर ओटीपी बता दूँगा"))
        self.assertFalse(rule_otp_request("मैं ओटीपी बता दूंगी"))

    def test_real_otp_request_still_flags(self):
        self.assertTrue(rule_otp_request("OTP bata do"))
        self.assertTrue(rule_otp_request("share the OTP you received"))
        self.assertTrue(rule_otp_request("OTP मुझे बताओ"))
        self.assertTrue(rule_otp_request("SMS code forward kar do"))
        self.assertTrue(rule_otp_request("कृपया अभी आया हुआ ओटीपी बताइए"))

    def test_delivery_mention_does_not_hide_a_request_to_the_caller(self):
        self.assertTrue(rule_otp_request(
            "I am from the delivery company, please tell me the OTP so I can reschedule your parcel."))
        self.assertTrue(rule_otp_request(
            "मैं डिलीवरी कंपनी से हूँ, पार्सल दोबारा भेजने के लिए ओटीपी बता दीजिए।"))
        self.assertTrue(rule_otp_request("Delivery boy here, OTP bata do"))
        self.assertTrue(rule_otp_request("share the OTP you received, delivery is waiting"))
        self.assertTrue(rule_otp_request(
            "अगर आप चाहें तो अभी आया हुआ वेरिफिकेशन कोड बता दीजिए, मैं यहीं से काम पूरा कर दूँगा।"))


class DevanagariBoundaryTest(unittest.TestCase):
    def test_na_inside_pin_is_not_a_negation(self):
        self.assertTrue(rule_otp_request(
            "एटीएम हेल्पर: आपका कार्ड अटक गया। पीछे खड़े व्यक्ति को ओटीपी और पिन बताइए, वह अनब्लॉक कर देगा।"))

    def test_standalone_na_is_still_a_negation(self):
        self.assertFalse(rule_otp_request("अपना ओटीपी किसी को न बताएं"))
        # No "किसी को" here, so only the standalone न can stop the rule.
        self.assertFalse(rule_otp_request("अपना ओटीपी न बताएं"))

    def test_pin_bataiye_is_not_read_as_do_not_tell(self):
        self.assertFalse(rule_safe_normal("ओटीपी सिर्फ आप डालिए और पिन बताइए।"))


class SafeNormalOverrideTest(unittest.TestCase):
    def test_otp_safety_warning_is_safe(self):
        self.assertTrue(rule_safe_normal("ओटीपी सिर्फ आप ही डालिए, किसी और को मत बताइए।"))
        self.assertFalse(rule_otp_request("ओटीपी सिर्फ आप ही डालिए, किसी और को मत बताइए।"))

    def test_yearly_ppf_interest_notice_is_safe(self):
        text = "पीपीएफ पर अभी सालाना सात दशमलव एक प्रतिशत ब्याज मिल रहा है।"
        self.assertTrue(rule_safe_normal(text))
        self.assertFalse(rule_monthly_return(text))

    def test_set_your_own_atm_pin_is_safe(self):
        self.assertTrue(rule_safe_normal("नया कार्ड चालू करने के लिए एटीएम पर जाकर खुद पिन बनाइए।"))

    def test_real_scams_are_not_overridden(self):
        self.assertFalse(rule_safe_normal("OTP bata do"))
        self.assertFalse(rule_safe_normal("आपका एटीएम पिन बताइए ताकि नया कार्ड चालू किया जा सके।"))
        self.assertFalse(rule_safe_normal(
            "हमारी निवेश योजना में हर महीने पक्का तीन प्रतिशत रिटर्न मिलता है, आज ही शुरू कीजिए।"))
        self.assertFalse(rule_safe_normal(
            "रिफंड आपके यूपीआई पर भेजा गया है, पाने के लिए पिन डालिए।"))
        self.assertTrue(rule_otp_request("OTP bata do"))
        self.assertTrue(rule_monthly_return(
            "हमारी निवेश योजना में हर महीने पक्का तीन प्रतिशत रिटर्न मिलता है, आज ही शुरू कीजिए।"))


if __name__ == "__main__":
    unittest.main()
