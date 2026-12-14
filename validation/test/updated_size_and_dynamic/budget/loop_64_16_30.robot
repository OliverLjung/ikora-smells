*** Test Cases ***
loop_64_16_30
    FOR    ${a}    IN RANGE    64
        FOR    ${b}    IN RANGE    16
            ${v0}    Set Variable    x
            ${v1}    Set Variable    x
            ${v2}    Set Variable    x
            ${v3}    Set Variable    x
            ${v4}    Set Variable    x
            ${v5}    Set Variable    x
            ${v6}    Set Variable    x
            ${v7}    Set Variable    x
            ${v8}    Set Variable    x
            ${v9}    Set Variable    x
            ${v10}    Set Variable    x
            ${v11}    Set Variable    x
            ${v12}    Set Variable    x
            ${v13}    Set Variable    x
            ${v14}    Set Variable    x
            ${v15}    Set Variable    x
            ${v16}    Set Variable    x
            ${v17}    Set Variable    x
            ${v18}    Set Variable    x
            ${v19}    Set Variable    x
            ${v20}    Set Variable    x
            ${v21}    Set Variable    x
            ${v22}    Set Variable    x
            ${v23}    Set Variable    x
            ${v24}    Set Variable    x
            ${v25}    Set Variable    x
            ${v26}    Set Variable    x
            ${v27}    Set Variable    x
            ${v28}    Set Variable    x
            ${v29}    Set Variable    x
            Run Keyword    Target ${b}
        END
    END
*** Keywords ***
Target ${number:\d+}
    No Operation
