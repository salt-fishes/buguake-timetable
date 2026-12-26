package com.buguake.timetable.campus

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * 注册 / 找回密码的接口层：字段与官方客户端一致、密码按 MD5 传、
 * 服务端 msg 原样透传、网络异常与解析异常正确分型。
 */
class YunmeiAuthTest {

    private class Captured {
        var url: String = ""
        var form: Map<String, String> = emptyMap()
        var headers: Map<String, String> = emptyMap()
    }

    private fun fakePost(
        captured: Captured,
        response: String = """{"success":true,"msg":"操作成功"}""",
    ): YunmeiPost = { url, form, headers ->
        captured.url = url
        captured.form = form
        captured.headers = headers
        response
    }

    @Test
    fun `sendCode posts tel to the official public endpoint without auth headers`() = runBlocking {
        val cap = Captured()
        val msg = YunmeiAuth.sendCode(" 13000000000 ", fakePost(cap))

        assertEquals("https://base.yunmeitech.com/phonecode/pub/getcode", cap.url)
        assertEquals("13000000000", cap.form["tel"])
        assertTrue(cap.headers.isEmpty())
        assertEquals("操作成功", msg)
    }

    @Test
    fun `register posts the same four fields as the official client`() = runBlocking {
        val cap = Captured()
        val msg = YunmeiAuth.register(
            tel = "13000000000",
            realName = " 张三 ",
            code = "123456",
            password = "Test1234",
            post = fakePost(cap),
        )

        assertEquals("https://base.yunmeitech.com/loginuser/pub/reg", cap.url)
        assertEquals("13000000000", cap.form["userTel"])
        assertEquals("张三", cap.form["realName"])
        assertEquals("123456", cap.form["loginValidCode"])
        // MD5("Test1234")：与官方 MD5(userPwd) 行为一致，明文密码不出网
        assertEquals("2c9341ca4cf3d87b9e4eb905d6a3ec45", cap.form["userPwd"])
        assertEquals("操作成功", msg)
    }

    @Test
    fun `resetPassword posts the new password as md5`() = runBlocking {
        val cap = Captured()
        YunmeiAuth.resetPassword("13000000000", "123456", "Test1234", fakePost(cap))

        assertEquals("https://base.yunmeitech.com/loginuser/pub/findpwd", cap.url)
        assertEquals("13000000000", cap.form["userTel"])
        assertEquals("123456", cap.form["loginValidCode"])
        assertEquals("2c9341ca4cf3d87b9e4eb905d6a3ec45", cap.form["userPwd"])
    }

    @Test
    fun `server failure message is surfaced verbatim`() {
        val cap = Captured()
        val e = assertThrows(YunmeiException::class.java) {
            runBlocking {
                YunmeiAuth.register(
                    "13000000000",
                    "张三",
                    "000000",
                    "Test1234",
                    fakePost(cap, """{"success":false,"msg":"注册失败，验证码无效！"}"""),
                )
            }
        }
        assertEquals("注册失败，验证码无效！", e.message)
        // 鉴权类失败不应被误判成网络失败（决定上层是否清凭据）
        assertTrue(e !is YunmeiNetworkException)
    }

    @Test
    fun `io failure becomes network exception so credentials are kept`() {
        assertThrows(YunmeiNetworkException::class.java) {
            runBlocking {
                YunmeiAuth.sendCode("13000000000") { _, _, _ -> throw IOException("boom") }
            }
        }
    }

    @Test
    fun `non json body reports parse failure instead of crashing`() {
        val e = assertThrows(YunmeiException::class.java) {
            runBlocking {
                YunmeiAuth.sendCode("13000000000") { _, _, _ -> "<html>502 Bad Gateway</html>" }
            }
        }
        assertEquals("响应解析失败", e.message)
    }

    @Test
    fun `password rule matches the official client`() {
        assertNull(YunmeiAuth.passwordError("Abcd1234"))
        assertNull(YunmeiAuth.passwordError("aB3" + "x".repeat(13))) // 16 位上限

        val message = "密码需 8-16 位，且同时包含数字、大写和小写字母"
        assertEquals(message, YunmeiAuth.passwordError("abcd1234")) // 缺大写
        assertEquals(message, YunmeiAuth.passwordError("ABCD1234")) // 缺小写
        assertEquals(message, YunmeiAuth.passwordError("Abcdefgh")) // 缺数字
        assertEquals(message, YunmeiAuth.passwordError("Abcd1234Abcd12345")) // 17 位
        assertEquals("请输入密码", YunmeiAuth.passwordError(""))
    }

    @Test
    fun `phone and code rules reject obviously wrong input before sending sms`() {
        assertNull(YunmeiAuth.phoneError("13000000000"))
        assertEquals("请输入手机号", YunmeiAuth.phoneError(""))
        assertEquals("请输入正确的手机号", YunmeiAuth.phoneError("1300000000"))
        assertEquals("请输入正确的手机号", YunmeiAuth.phoneError("1300000000a"))

        assertNull(YunmeiAuth.codeError("123456"))
        assertEquals("请输入短信验证码", YunmeiAuth.codeError(""))
        assertEquals("验证码为 6 位数字", YunmeiAuth.codeError("12345"))
        assertEquals("验证码为 6 位数字", YunmeiAuth.codeError("12345a"))
    }

    @Test
    fun `confirm password must match`() {
        assertNull(YunmeiAuth.confirmError("Abcd1234", "Abcd1234"))
        assertEquals("两次输入的密码不一致", YunmeiAuth.confirmError("Abcd1234", "Abcd12345"))
    }
}
