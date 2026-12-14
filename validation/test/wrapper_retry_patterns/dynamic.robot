*** Settings ***
Library    Collections
Library    String
Library    XML
*** Test Cases ***
Expect Error Return
    ${target}    Run Keyword And Expect Error    *    Fail    Actual Keyword
    Run Keyword    ${target}
Retry Return
    ${target}    Wait Until Keyword Succeeds    1x    0s    Set Variable    Actual Keyword
    Run Keyword    ${target}
Continue On Failure Return
    ${target}    Run Keyword And Continue On Failure    Set Variable    Actual Keyword
    Run Keyword    ${target}
Eval String Format
    ${target}    Evaluate    '{0} {1}'.format(*('Actual','Keyword'))
    Run Keyword    ${target}
Eval itertools Chain
    ${target}    Evaluate    ''.join(__import__('itertools').chain('Actual ', 'Keyword'))
    Run Keyword    ${target}
Eval List Filter
    ${target}    Evaluate    list(filter(None, ['', 'Actual Keyword']))[0]
    Run Keyword    ${target}
Eval Base64 urlsafe
    ${target}    Evaluate    __import__('base64').urlsafe_b64decode('QWN0dWFsIEtleXdvcmQ=').decode()
    Run Keyword    ${target}
Ignore Error Return
    ${status}    ${target}    Run Keyword And Ignore Error    Set Variable    Actual Keyword
    Should Be Equal    ${status}    PASS
    Run Keyword    ${target}
Try Except Return Pattern
    ${target}    Error Return
    Run Keyword    ${target}
Eval HTML Unescape
    ${target}    Evaluate    __import__('html').unescape('Actual&#32;Keyword')
    Run Keyword    ${target}
Nested Scope Forward
    VAR    ${target}    Actual Keyword
    Forward A    ${target}
*** Keywords ***
Actual Keyword
    No Operation
Return Wrapper
    Run Keyword And Return    Set Variable    Actual Keyword
Conditional Return
    Run Keyword And Return If    $True    Set Variable    Actual Keyword
    RETURN    Wrong Keyword
Error Return
    TRY
        Fail    ignored
    EXCEPT
        RETURN    Actual Keyword
    END
Group Return
    GROUP    some
        RETURN    Actual Keyword
    END
Loop Return
    FOR    ${x}    IN    Actual Keyword
        RETURN    ${x}
    END
While Return
    WHILE    $True
        RETURN    Actual Keyword
    END
Forward A
    [Arguments]    ${name}
    Forward B    ${name}
Forward B
    [Arguments]    ${name}
    Run Keyword    ${name}
