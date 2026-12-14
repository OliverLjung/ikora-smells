*** Settings ***
Library          Collections
Library          OperatingSystem

*** Variables ***
&{BIG}      k1=v    k2=v    k3=v    k4=v    k5=v    k6=v    k7=v    k8=v    k9=v    k10=v    k11=v    k12=v

*** Test Cases ***
O1 Control Name From Environment First
    Walk    ${BIG}
    ${n}    Get Environment Variable    TARGET_KEYWORD
    Run Keyword    ${n}

O2 Same Body Second
    Walk    ${BIG}
    Log    after

O3 Same Body Third
    Walk    ${BIG}
    Log    after

*** Keywords ***
Walk
    [Arguments]    ${data}
    ${keys}=    Get Dictionary Keys    ${data}
    FOR    ${a}    IN    @{keys}
        FOR    ${b}    IN    @{keys}
            ${v}=    Get From Dictionary    ${data}    ${a}
            Set To Dictionary    ${data}    ${b}=${v}
        END
    END
