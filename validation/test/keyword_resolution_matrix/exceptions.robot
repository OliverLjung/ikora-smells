*** Settings ***
Library    String
*** Test Cases ***
Regex Handler Bound Message
    TRY
        Fail    Target Action
    EXCEPT    ^Target.*    type=REGEXP    AS    ${message}
        Run Keyword    ${message}
    END

Glob Handler Bound Message
    TRY
        Fail    Target Action
    EXCEPT    Target*    type=GLOB    AS    ${message}
        Run Keyword    ${message}
    END

Starts Handler Bound Message
    TRY
        Fail    Target Action
    EXCEPT    Target    type=START    AS    ${message}
        Run Keyword    ${message}
    END

Exact Handler Bound Message
    TRY
        Fail    Target Action
    EXCEPT    Target Action    AS    ${message}
        Run Keyword    ${message}
    END

Glob Handler Split Message
    TRY
        Fail    error: Target Action
    EXCEPT    error: *    type=GLOB    AS    ${message}
        @{parts}=    Split String    ${message}    :${SPACE}
        Run Keyword    ${parts}[1]
    END

*** Keywords ***
Target Action
    No Operation
