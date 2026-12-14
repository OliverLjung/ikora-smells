*** Settings ***
Library          Collections
Library          String

*** Keywords ***
Read Path
    [Arguments]    ${data}    ${path}    ${default}=${None}
    @{parts}    Split String    ${path}    separator=.
    ${current}    Set Variable    ${data}
    FOR    ${part}    IN    @{parts}
        ${found}    Get Regexp Matches    ${part}    ^([^.\\]\\[]+)(\\[(\\d+)\\])?$    1    3
        ${state}    ${key}    Run Keyword And Ignore Error    Set Variable    ${found[0][0]}
        IF    "${state}" == "FAIL"
            RETURN    ${default}
        END
        ${state}    ${current}    Run Keyword And Ignore Error    Get From Dictionary    ${current}    ${key}
        IF    "${state}" == "FAIL"
            IF    $default is None
                Fail    missing path
            END
            RETURN    ${default}
        END
    END
    RETURN    ${current}
