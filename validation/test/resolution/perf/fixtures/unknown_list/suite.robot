*** Settings ***
Library          Collections

*** Variables ***
&{BIG}      k1=v    k2=v    k3=v    k4=v    k5=v    k6=v    k7=v    k8=v    k9=v    k10=v    k11=v    k12=v
&{SMALL}    k1=v    k2=v

*** Test Cases ***
U1 First Test Visits Library List
    Visit Keys    ${BIG}
    Log    after

U2 Second Test Visits Library List
    Visit Keys    ${BIG}
    Log    after

U3 Control Visits Short Library List
    Visit Keys    ${SMALL}
    Log    after

*** Keywords ***
Visit Keys
    [Arguments]    ${data}
    ${keys}=    Get Dictionary Keys    ${data}
    FOR    ${a}    IN    @{keys}
        FOR    ${b}    IN    @{keys}
            ${v}=    Get From Dictionary    ${data}    ${a}
            Set To Dictionary    ${data}    ${b}=${v}
        END
    END
