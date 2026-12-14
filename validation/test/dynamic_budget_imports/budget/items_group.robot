*** Settings ***
Resource    helper.resource
Variables    vars.json
*** Variables ***
@{VALUES}    0    1    2    3    4    5    6    7    8    9    10    11    12    13    14    15    16    17    18    19    20    21    22    23    24    25    26    27    28    29    30    31
*** Test Cases ***
items group
    FOR    ${a}    IN    @{VALUES}
        FOR    ${b}    IN RANGE    32
            GROUP    context
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
                Run Keyword    ${TARGET}
            END
        END
    END
