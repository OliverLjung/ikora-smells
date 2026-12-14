*** Settings ***
Resource    ${paths.first}
*** Variables ***
&{paths}    first=../../../shared assets/res files/keywords.resource
*** Test Cases ***
20_table_dict_dot
    Shared Action
