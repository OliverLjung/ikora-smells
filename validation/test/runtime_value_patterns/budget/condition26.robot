*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword If    $True    ${target}
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
