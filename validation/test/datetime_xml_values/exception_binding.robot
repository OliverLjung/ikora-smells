*** Settings ***
Library    String
*** Test Cases ***
Regexp Exception Binding
    TRY
        Fail    Actual Keyword
    EXCEPT    ^Actual.*    type=REGEXP    AS    ${message}
        Run Keyword    ${message}
    END
Glob Exception Binding
    TRY
        Fail    Actual Keyword
    EXCEPT    Actual*    type=GLOB    AS    ${message}
        Run Keyword    ${message}
    END
Exact Exception Binding Control
    TRY
        Fail    Actual Keyword
    EXCEPT    Actual Keyword    AS    ${message}
        Run Keyword    ${message}
    END
Exception Message Split
    TRY
        Fail    error: Actual Keyword
    EXCEPT    error: *    type=GLOB    AS    ${message}
        ${parts}    Split String    ${message}    :${SPACE}
        Run Keyword    ${parts}[1]
    END
*** Keywords ***
Actual Keyword
    No Operation
