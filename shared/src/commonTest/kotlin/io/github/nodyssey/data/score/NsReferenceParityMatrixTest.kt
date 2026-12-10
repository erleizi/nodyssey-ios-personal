package io.github.nodyssey.data.score

import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Frozen, entirely synthetic reference outputs for NodeSeek Pro Max 2.6.18's V3.2. The independent
 * oracle uses the upstream rank baselines, not our evaluator. A mismatch names the exact input
 * and metric. This test runs on JVM and Apple without JavaScript, a network or a real profile.
 */
class NsReferenceParityMatrixTest {
    @Test
    fun everyRankAcrossTenureAndActivityBoundariesMatchesTheReference() {
        val cases = mutableSetOf(listOf(360, 4, 20, 418, 1600, 3000), listOf(0, 0, 0, 0, 0, 0), listOf(45, 4, 15, 100, 100, -20), listOf(7, 0, 2, 20, 100, 50))
        for (day in listOf(0, 1, 7, 8, 10, 11, 30, 31, 45, 46, 90, 91, 135, 136, 180, 270, 271, 365, 405, 406, 495, 496, 547, 548)) {
            for (rank in 0..6) {
                for ((p, c) in listOf(2.0 to 10.0, 3.0 to 20.0, 4.0 to 30.0, 0.25 to 2.1)) {
                    cases.add(listOf(day, rank, (day + rank) % 100, floor(day * p).toInt(), floor(day * c).toInt(), day * 8 - 1))
                }
            }
        }
        val ordered = cases.sortedWith { a, b -> a.indices.firstOrNull { a[it] != b[it] }?.let { a[it].compareTo(b[it]) } ?: 0 }
        val keys = listOf(NsField.DAYS, NsField.LEVEL, NsField.STARS, NsField.POSTS, NsField.COMMENTS, NsField.LEGS)
        val expected = outputs.flatMap { it.split(' ') }.map { it.toInt(36) }
        assertEquals(655, ordered.size)
        assertEquals(expected.size, ordered.size)
        ordered.forEachIndexed { i, row ->
            val fields = keys.mapIndexed { j, field -> field to NsScalar.Numeric(row[j].toDouble()) }.toMap()
            val result = assertIs<NsReferenceScore.Calculated>(NsScoreModel.evaluate(NsScoreInput(fields = fields), nowMillis = 1_780_000_000_000L))
            val packed = expected[i]
            assertEquals(packed ushr 21, result.c, "C for $row")
            assertEquals(((packed ushr 7) and 16383) / 100.0, result.r, 1e-8, "R for $row")
            assertEquals(packed and 127, result.s, "S for $row")
        }
    }

    private companion object {
        // One base-36 integer per reference calculation: C << 21 | hundredths(R) << 7 | S.
        val outputs = listOf(
            "1qsmqd 1qrt3r 1taj2v 1ujh94 1x1dlm 1zjorf 23aja6 25sfmo 1ruzvp 1u9lpq 1vs0m2 1vzk7e 1t1h63 1vfo6t",
            "1ww10m 1x2qzb 1uc2lk 1wt5bg 1ye13n 1yn7y8 1wtyy2 1z9eeq 20s84d 2106j0 20j67l 2378rq 24v092 24xc75",
            "231w6p 25lfsg 277579 27f8jn 25jsj7 2823p0 29mknw 29w6br 20pr8j 1vijvz 1z8zlf 220co0 227w9c 1wpusz",
            "20fgvt 234rvv 23bhuk 1y0v1s 21sy0g 24mryw 24vytg 20ickz 24973q 270yzm 278xe9 22wyf0 26y3ah 29usy2",
            "29x4w5 25foe4 29cab7 2c6xw9 2cf18n 27yt6k 2bsy7r 2emdcw 2evz0r 1vh1ki 1z8lro 21wieg 2238d6 1wo7jr",
            "20fewp 231jci 237jmt 1xyxx0 21sab6 24ibz6 24qhao 20ghfb 248rav 26x0rv 2743kr 22wyf0 26wpws 29p9g6",
            "29x4w5 25fkfw 29beph 2c261v 2cbdvz 27xgse 2bs8jd 2ehxd6 2eqfiv 1wpmwk 21qi46 21wieg 23c6jf 1xxik7",
            "22xb97 231jci 24ght2 1z8lro 24a6no 24ibz6 25zfgx 21q59y 26qnnd 26x0rv 28d1r0 245wl9 29em9a 29p9g6",
            "2b632e 27x3y7 2d2988 2db484 2eta8h 2afd4w 2fj324 2fqvjf 2h8bvd 20h73p 25hcmx 25ncx7 273126 21opx5",
            "26o5ry 26sdv9 287cbt 22zt4m 28116f 2896hx 29q9zo 25hcmx 2ahi64 2anvam 2c3w9r 295pa9 2eeeya 2ep256",
            "2g5vre 2bnygy 2gt3qz 2h1yqv 2ik4r8 2e67nn 2j9xkv 2jhq26 2kz6e4 27y6gt 2bq3i6 2bw3sg 2dbrxf 295pa9",
            "2cwwn7 2d14qi 2eg372 2agshp 2e9s1o 2ehxd6 2fz0ux 2cxz5t 2gq91d 2gwm5v 2icn50 2feg5i 2je7na 2jouu6",
            "2l5oge 2hwpc7 2lswfz 2m1rfv 2njxg8 2keyiw 2o9q9v 2ohir6 2pyz34 27ybwd 2bpt4u 2bva5u 2dac2u 295pa9",
            "2cwv5v 2d0rej 2ef6ls 2agjlq 2e9a9p 2egnfx 2fwyse 2cy4ld 2gpx6p 2gvpkl 2ib2ug 2feg5i 2jd6m0 2jmrab",
            "2l5oge 2hwnuv 2ls8qo 2m08mm 2nhi1p 2kevk9 2o970k 2og8tx 2pwvj9 27ybwd 2bpt4u 2d48c3 2eja93 295pa9",
            "2cwv5v 2e9pks 2fo4s1 2ag88v 2e9a9p 2fplm6 2h5wyn 2cxt8h 2gpx6p 2i4nqu 2jk10p 2i8nfx 2feg5i 2jd6m0",
            "2kvpgk 2memmn 2hwnuv 2ls8qo 2n96sv 2oqg7y 2kevk9 2o970k 2pp706 2r5tpi 2ag88v 2e7phc 2fm4ol 2h16ll",
            "2bnlmr 2ferid 2grlxa 2i614j 2cyfy8 2gr6m7 2i7hyo 2jntb5 2ffpkz 2j7tj7 2kmk3c 2m1xd7 2hwci0 2lv2yi",
            "2ndlt2 2owiz5 2kek7d 2oa536 2pr35d 2r8ckg 2mwrwr 2qr3d2 2s73co 2tnq20 2ffpkz 2hyk03 2jcz7c 2jj2y3",
            "2gnebr 2j5m14 2kigg1 2knxh1 2hxxad 2ki14y 2lychf 2m5pnn 2kfi9z 2myo1y 2odem3 2ojtpp 2mw570 2plxh9",
            "2r4gbt 2refbn 2pecwd 2s0zlx 2thxo4 2tq8wy 2rwklr 2uhxvt 2vxxvf 2w5mei 2fftj7 2hy9ms 2jc5kq 2jhn3i",
            "2gnebr 2j5kjs 2ki342 2kn0vr 2hxpvp 2khjcz 2lx2k5 2m3nl3 2kfcco 2myc7b 2oci0t 2oi9f4 2mw570 2pkwfz",
            "2r2crx 2rbeoq 2pebf1 2s0bwm 2tgeuw 2tntig 2rwhn3 2uhemi 2vwny5 2w3ium 2fftj7 2j77t1 2jc5kq 2kql9r",
            "2gnebr 2keiq1 2ki342 2lvz20 2hxpvp 2lqhj8 2lx2k5 2nclrc 2kfcco 2o7adk 2oci0t 2pr7ld 2mw570 2qtum8",
            "2r2crx 2skcuz 2pebf1 2t9a2v 2tgeuw 2uwrop 2rwhn3 2vqcsr 2vwny5 2xch0v 2hxpvp 2lp45j 2lu1x8 2n8hm9",
            "2j5ao9 2mwf2j 2mzzgk 2odvei 2kfm87 2o8dvq 2oeywn 2pui3u 2mx8p6 2qp6q2 2quedb 2s93xv 2pe1ji 2tbqyq",
            "2tk94f 2v297h 2rw7rj 2vr6fd 2vyb7e 2xeo17 2uedzl 2y8959 2yekan 2zuddd 2loaix 2o70i1 2pkwfz 2pqdyr",
            "2mw570 2pebf1 2qqtzb 2qvrr0 2o6gqy 2qqa88 2s5tfe 2scegc 2qo37x 2t732k 2ul8w2 2ur0ad 2t4w29 2vtnb8",
            "2xb3n6 2xk5jz 2vn2aa 2y92rv 2zp5q5 2zwkdp 2y58ic 30q5hr 325ete 32c9pv 2loaix 2o70i1 2pkwfz 2qzc50",
            "2mw570 2pebf1 2qqtzb 2s4px9 2o6gqy 2qqa88 2s5tfe 2tlcml 2qo37x 2t732k 2ul8w2 2vzygm 2t4w29 2vtnb8",
            "2xb3n6 2yt3q8 2vn2aa 2y92rv 2zp5q5 315ijy 2y58ic 30q5hr 325ete 33l7w4 2o6gqy 2qowuj 2s2ssh 2th8hi",
            "2pe1ji 2rw7rj 2t8qbt 2umm9r 2qod3g 2t86kq 2unprw 2w38z3 2t5zkf 2vozf2 2x358k 2yhut4 2vmser 2ybjnq",
            "2zszzo 31b02q 2y4yms 30qz4d 32722n 33newg 30n4uu 3381u9 34nb5w 36348m 2wyhce 2o6gqy 2ufrda 2vtnb8",
            "2vz4u0 2pe1ji 2vn2aa 2wzkuk 2x4im9 2qod3g 2wz13h 2yekan 2yl5bl 2t5zkf 2zftxt 30tzrb 30zr5m 2vmser",
            "322e6h 33juif 33swf8 2y4yms 34htn4 35xwle 365b8y 30n4uu 36ywd0 38e5on 38l0l4 2mxikp 2rxv0s 2tbqyq",
            "2th8hi 2o53d9 2t55xs 2uhoi2 2umm9r 2pfex7 2uh4qz 2vwny5 2w38z3 2rx1e6 2wxxlb 2yc3et 2yhut4 2udu8i",
            "2zkhtz 311y5x 31b02q 2ww0gj 31zxam 33g08w 33newg 2ze6ol 34h00i 35w9c5 36348m 2pfex7 2ufrda 2vtnb8",
            "2vz4u0 2qmzpr 2vn2aa 2wzkuk 2x4im9 2rxb9p 2wz13h 2yekan 2yl5bl 2uexqo 2zftxt 30tzrb 30zr5m 2wvql0",
            "322e6h 33juif 33swf8 2zdwt1 34htn4 35xwle 365b8y 31w313 36ywd0 38e5on 38l0l4 2vo5sg 2wxnps 2ybjnq",
            "2yh16i 2wvql0 2y4yms 2zhh72 2zmeyr 2y624y 2zgxfz 30wgn5 3131o3 30nolx 31xqab 33bw3t 33hni4 334hg9",
            "34kaiz 361qux 36asrq 30muza 31zxam 33g08w 33newg 34dzdl 35py6r 3757ie 37c2ev 2y624y 2zfk2a 30tg08",
            "30yxj0 2zdmxi 30muza 31zdjk 324bb9 30nyhg 31ytsh 33eczn 33ky0l 335kyf 34fmmt 35tsgb 35zjum 30ml3r",
            "322e6h 33juif 33swf8 34dpi1 35qrtd 376urn 37e9f7 36vvq3 387uj9 39n3uw 39tyrd 2y624y 2zfk2a 30tg08",
            "30yxj0 2zdmxi 30muza 31zdjk 324bb9 30nyhg 31ytsh 33eczn 33ky0l 335kyf 34fmmt 35tsgb 35zjum 35mdsr",
            "3726vh 38jn7f 38sp48 384k0s 39hmc4 3axpae 3b53xy 3amq8u 3byp20 3ddydn 3dkta4 30nyhg 31xges 33bccq",
            "33gtvi 31vja0 334rbs 34h9w2 34m7nr 335uty 34gq4z 35w9c5 362ud3 35nhax 36xizb 38bost 38hg74 384a59",
            "39k37z 3b1jjx 3balgq 3amgda 3bziom 3dflmw 3dn0ag 3d4mlc 3eglei 3fvuq5 3g2pmm",
        )
    }
}
